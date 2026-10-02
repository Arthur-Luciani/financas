package dev.financas.infra.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import dev.financas.application.statement.UnreadableStatementException;
import dev.financas.domain.statement.ParsedStatement;
import dev.financas.domain.statement.StatementLine;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Le o texto do "Extrato Consolidado Inteligente" mensal do Santander (PDF exportado
 * pelo app) e devolve um {@link ParsedStatement}.
 *
 * <p>Formato da secao "Movimentacao", na ordem em que o texto sai do PDF:
 *
 * <pre>
 * SALDO EM 31/07 28.477,60                       &lt;- saldo inicial
 * 03/08 DEBITO VISA ELECTRON BRASIL              &lt;- data do lancamento so na 1a linha do dia
 * 03/08 GIASSI SUPERMERCA                        &lt;- continuacao (data aqui = data da compra)
 * 064571 9,90- 28.467,70                         &lt;- documento, valor, saldo do dia (opcional)
 * 18/08 PIX ENVIADO Pix Marketplace - 576,84-    &lt;- tudo numa linha so tambem acontece
 * SALDO EM 31/08 22.399,95                       &lt;- saldo final
 * </pre>
 *
 * Cada movimentacao termina na linha com documento + valor; tudo que veio antes dela desde
 * a movimentacao anterior e a descricao. Cabecalhos/rodapes de pagina no meio da secao sao
 * ignorados. Qualquer erro de leitura aparece na conferencia de saldos
 * ({@link ParsedStatement#checkBalances()}), que confere inclusive o saldo de cada dia.
 *
 * <p>Reconhecido pelo titulo "EXTRATO CONSOLIDADO INTELIGENTE" e pelo codigo de layout
 * "Extrato_PF_A4_Inteligente" do rodape - marcas do conteudo, que nao dependem de como o
 * arquivo foi exportado ou renomeado.
 */
@Component
final class SantanderStatementParser implements StatementFormat {

	/** Prefixo do banco na identificacao da conta. */
	static final String BANK = "santander";

	private static final List<String> MARKERS = List.of("EXTRATO CONSOLIDADO INTELIGENTE", "Extrato_PF_A4_Inteligente");

	private static final String MONEY = "\\d{1,3}(?:\\.\\d{3})*,\\d{2}-?";

	private static final Pattern PERIOD = Pattern.compile("Resumo\\s*-\\s*(\\p{L}+)/(\\d{4})");

	private static final Pattern BRANCH = Pattern.compile("Ag[eê]ncia\\D{0,40}?(\\d{4})");

	private static final Pattern ACCOUNT_NUMBER = Pattern.compile("(\\d{2}\\.\\d{6}-\\d)");

	private static final Pattern BALANCE_LINE = Pattern.compile("^SALDO EM (\\d{2})/(\\d{2})\\s+(" + MONEY + ")$");

	private static final Pattern AMOUNT_LINE = Pattern
		.compile("^(?<text>.*?)\\s*(?<doc>\\d{3,}|-)\\s+(?<amount>" + MONEY + ")(?:\\s+(?<balance>" + MONEY + "))?$");

	private static final Pattern LEADING_DATE = Pattern.compile("^(\\d{2})/(\\d{2})(?:\\s+(.*))?$");

	private static final List<Pattern> PAGE_NOISE = List.of(Pattern.compile("^Extrato_PF.*"),
			Pattern.compile("^BALP_.*"), Pattern.compile("^Pagina:.*"),
			Pattern.compile("^EXTRATO CONSOLIDADO INTELIGENTE$"), Pattern.compile("^\\p{L}+/\\d{4}$"),
			Pattern.compile("^Data\\s+Descri.*"));

	/**
	 * Prefixos conhecidos da descricao do Santander -> natureza. Ordem importa: o mais
	 * especifico primeiro ("PIX ENVIADO OPEN FINANCE" antes de "PIX ENVIADO").
	 */
	private static final List<Map.Entry<String, TransactionKind>> KNOWN_PREFIXES = List.of(
			Map.entry("PIX ENVIADO OPEN FINANCE", TransactionKind.PIX_SENT),
			Map.entry("PIX ENVIADO", TransactionKind.PIX_SENT),
			Map.entry("PIX RECEBIDO", TransactionKind.PIX_RECEIVED),
			Map.entry("PIX DEVOLVIDO", TransactionKind.PIX_RETURNED),
			Map.entry("DEBITO VISA ELECTRON BRASIL", TransactionKind.DEBIT_CARD),
			Map.entry("TED CONTA SALARIO", TransactionKind.TRANSFER_RECEIVED),
			Map.entry("TED RECEBIDA", TransactionKind.TRANSFER_RECEIVED),
			Map.entry("TED ENVIADA", TransactionKind.TRANSFER_SENT),
			Map.entry("PAGAMENTO DE BOLETO", TransactionKind.BILL_PAYMENT),
			Map.entry("PAGAMENTO DE TITULO", TransactionKind.BILL_PAYMENT),
			Map.entry("REMUNERACAO APLICACAO AUTOMATICA", TransactionKind.INVESTMENT_YIELD));

	private static final Map<String, Integer> MONTHS = Map.ofEntries(Map.entry("janeiro", 1),
			Map.entry("fevereiro", 2), Map.entry("marco", 3), Map.entry("março", 3), Map.entry("abril", 4),
			Map.entry("maio", 5), Map.entry("junho", 6), Map.entry("julho", 7), Map.entry("agosto", 8),
			Map.entry("setembro", 9), Map.entry("outubro", 10), Map.entry("novembro", 11),
			Map.entry("dezembro", 12));

	@Override
	public String description() {
		return "extrato mensal do Santander (PDF)";
	}

	@Override
	public boolean recognizes(String text) {
		return MARKERS.stream().anyMatch(text::contains);
	}

	@Override
	public ParsedStatement parse(String text) {
		YearMonth period = parsePeriod(text);
		String account = parseAccount(text);

		BigDecimal opening = null;
		BigDecimal closing = null;
		List<StatementLine> lines = new ArrayList<>();
		List<String> pending = new ArrayList<>();
		// as linhas do PDF desta movimentacao, como vieram (ADR-0010)
		List<String> raw = new ArrayList<>();
		LocalDate postingDate = null;

		for (String rawLine : text.split("\\R")) {
			String line = rawLine.strip();
			if (line.isEmpty() || isPageNoise(line)) {
				continue;
			}
			Matcher balance = BALANCE_LINE.matcher(line);
			if (balance.matches()) {
				if (opening == null) {
					opening = parseMoney(balance.group(3));
					continue;
				}
				closing = parseMoney(balance.group(3));
				break;
			}
			if (opening == null) {
				continue; // ainda antes da secao de movimentacao
			}
			raw.add(line);

			Matcher amount = AMOUNT_LINE.matcher(line);
			String textPart = amount.matches() ? amount.group("text").strip() : line;
			if (!textPart.isEmpty()) {
				if (pending.isEmpty()) {
					// primeira linha de uma movimentacao: data inicial, se houver, e a do lancamento
					Matcher date = LEADING_DATE.matcher(textPart);
					if (date.matches()) {
						postingDate = dateUpTo(period, date.group(1), date.group(2));
						textPart = date.group(3) == null ? "" : date.group(3);
					}
				}
				if (!textPart.isEmpty()) {
					pending.add(textPart);
				}
			}
			if (amount.matches()) {
				if (postingDate == null || pending.isEmpty()) {
					throw new UnreadableStatementException("Movimentação sem data ou descrição: \"" + line + "\"");
				}
				lines.add(toLine(postingDate, pending, amount, String.join("\n", raw)));
				pending.clear();
				raw.clear();
			}
		}

		if (opening == null || closing == null) {
			throw new UnreadableStatementException(
					"Não encontrei o saldo inicial e final (\"SALDO EM dd/mm\"). Este é mesmo o extrato mensal do Santander?");
		}
		return new ParsedStatement(account, period, opening, closing, lines);
	}

	private static StatementLine toLine(LocalDate postingDate, List<String> pending, Matcher amount, String rawText) {
		String first = pending.getFirst();
		TransactionKind kind = TransactionKind.OTHER;
		String description = first;
		String counterparty = String.join(" ", pending.subList(1, pending.size()));
		for (Map.Entry<String, TransactionKind> prefix : KNOWN_PREFIXES) {
			if (first.startsWith(prefix.getKey())) {
				kind = prefix.getValue();
				description = prefix.getKey();
				counterparty = (first.substring(prefix.getKey().length()).strip() + " " + counterparty).strip();
				break;
			}
		}

		LocalDate purchaseDate = null;
		Matcher date = LEADING_DATE.matcher(counterparty);
		if (date.matches() && date.group(3) != null) {
			purchaseDate = dateUpTo(YearMonth.from(postingDate), date.group(1), date.group(2));
			counterparty = date.group(3);
		}

		String doc = amount.group("doc");
		String balance = amount.group("balance");
		return new StatementLine(postingDate, kind, description, counterparty.isEmpty() ? null : counterparty,
				purchaseDate, "-".equals(doc) ? null : doc, parseMoney(amount.group("amount")),
				balance == null ? null : parseMoney(balance), rawText);
	}

	private static YearMonth parsePeriod(String text) {
		Matcher m = PERIOD.matcher(text);
		if (!m.find()) {
			throw new UnreadableStatementException(
					"Não encontrei o mês do extrato (\"Resumo - mês/ano\"). Este é mesmo o extrato mensal do Santander?");
		}
		Integer month = MONTHS.get(m.group(1).toLowerCase(Locale.ROOT));
		if (month == null) {
			throw new UnreadableStatementException("Mês desconhecido no extrato: " + m.group(1));
		}
		return YearMonth.of(Integer.parseInt(m.group(2)), month);
	}

	private static String parseAccount(String text) {
		Matcher branch = BRANCH.matcher(text);
		Matcher number = ACCOUNT_NUMBER.matcher(text);
		if (!branch.find() || !number.find()) {
			throw new UnreadableStatementException("Não encontrei agência e conta no extrato");
		}
		return BANK + ":" + branch.group(1) + "/" + number.group(1);
	}

	private static boolean isPageNoise(String line) {
		return PAGE_NOISE.stream().anyMatch(p -> p.matcher(line).matches());
	}

	/**
	 * Data "dd/mm" (sem ano) que cai no mes {@code reference} ou antes dele - ex.: compra
	 * de 30/12 lancada em janeiro e do ano anterior.
	 */
	private static LocalDate dateUpTo(YearMonth reference, String day, String month) {
		int m = Integer.parseInt(month);
		int year = m > reference.getMonthValue() ? reference.getYear() - 1 : reference.getYear();
		return LocalDate.of(year, m, Integer.parseInt(day));
	}

	/** "28.477,60" -> 28477.60; "9,90-" -> -9.90. */
	static BigDecimal parseMoney(String value) {
		boolean negative = value.endsWith("-");
		String digits = (negative ? value.substring(0, value.length() - 1) : value).replace(".", "").replace(',', '.');
		BigDecimal amount = new BigDecimal(digits);
		return negative ? amount.negate() : amount;
	}
}
