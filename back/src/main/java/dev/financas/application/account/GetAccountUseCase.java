package dev.financas.application.account;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Component;

import dev.financas.application.rule.Reclassifier;
import dev.financas.application.statement.StatementRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Caso de uso: a tela Conta - quanto ha na conta corrente, segundo os extratos importados.
 * So leitura, sem tabela propria: o saldo de cada dia sai do saldo inicial do extrato mais
 * as transacoes em ordem (a importacao ja conferiu que isso bate com o saldo final), e o
 * saldo "atual" e o final do ultimo extrato. Nao ha ligacao com o banco: a tela diz a data.
 *
 * Uma entrada por conta (hoje so uma); os meses vao do primeiro ao ultimo importado,
 * com os buracos marcados.
 */
@Component
public class GetAccountUseCase {

	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;
	private final Reclassifier reclassifier;

	public GetAccountUseCase(StatementRepository statementRepository, TransactionRepository transactionRepository,
			Reclassifier reclassifier) {
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.reclassifier = reclassifier;
	}

	/**
	 * @param account    a conta como o app guarda ("santander:0938/01.027295-4")
	 * @param bank       o banco para a tela ("Santander")
	 * @param branch     agencia; nula se a conta nao segue o formato
	 * @param number     numero da conta; nulo se a conta nao segue o formato
	 * @param balanceDate o dia do saldo mais recente (ultimo dia do ultimo extrato)
	 * @param balance    o saldo nesse dia
	 * @param months     do mais antigo ao mais recente, com os meses sem extrato
	 * @param days       o saldo no fim de cada dia com movimento (e no dia antes do primeiro
	 *                   extrato e no fim de cada mes), em ordem
	 * @param highlights entradas (menos rendimentos) e extraordinarios, para marcar na curva
	 */
	public record Account(String account, String bank, String branch, String number, LocalDate balanceDate,
			BigDecimal balance, List<Month> months, List<Day> days, List<Highlight> highlights) {
	}

	/**
	 * Um mes em livro-caixa: saldo inicial + entradas - saidas = saldo final.
	 *
	 * @param imported  ha extrato deste mes (senao, os valores sao nulos)
	 * @param continues abre com o saldo final do mes anterior (falso no primeiro, ou se o
	 *                  anterior falta, ou se nao bate)
	 */
	public record Month(YearMonth period, boolean imported, BigDecimal opening, BigDecimal income,
			BigDecimal outflow, BigDecimal closing, boolean continues) {
	}

	public record Day(LocalDate date, BigDecimal balance) {
	}

	public record Highlight(long transactionId, LocalDate date, String name, BigDecimal amount,
			boolean extraordinary) {
	}

	public List<Account> execute() {
		Map<String, List<Statement>> byAccount = new TreeMap<>();
		for (Statement s : statementRepository.findAll()) {
			byAccount.computeIfAbsent(s.account(), a -> new ArrayList<>()).add(s);
		}
		Classifier book = reclassifier.classifier();
		List<Account> accounts = new ArrayList<>();
		byAccount.forEach((account, statements) -> accounts.add(accountOf(account, statements, book)));
		return accounts;
	}

	/** O nome gravado; o cadastro so resolve uma transacao que ainda nao tem (a subida preenche). */
	private static String nameOf(Transaction t, Classifier book) {
		return (t.resolution() != null ? t.resolution() : book.resolve(t)).name();
	}

	private Account accountOf(String account, List<Statement> statements, Classifier book) {
		statements.sort(Comparator.comparing(Statement::period));
		Map<YearMonth, Statement> byPeriod = new LinkedHashMap<>();
		statements.forEach(s -> byPeriod.put(s.period(), s));

		List<Month> months = new ArrayList<>();
		List<Day> days = new ArrayList<>();
		List<Highlight> highlights = new ArrayList<>();
		Statement first = statements.getFirst();
		Statement last = statements.getLast();
		days.add(new Day(first.period().atDay(1).minusDays(1), first.openingBalance()));

		Statement previous = null;
		for (YearMonth m = first.period(); !m.isAfter(last.period()); m = m.plusMonths(1)) {
			Statement s = byPeriod.get(m);
			if (s == null) {
				months.add(new Month(m, false, null, null, null, null, false));
				previous = null;
				continue;
			}
			List<Transaction> txs = transactionRepository.findByStatement(s.id())
				.stream()
				.sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::sequence))
				.toList();
			BigDecimal income = BigDecimal.ZERO;
			BigDecimal outflow = BigDecimal.ZERO;
			BigDecimal running = s.openingBalance();
			Map<LocalDate, BigDecimal> endOfDay = new TreeMap<>();
			for (Transaction t : txs) {
				if (t.amount().signum() > 0) {
					income = income.add(t.amount());
				}
				else {
					outflow = outflow.add(t.amount().negate());
				}
				running = running.add(t.amount());
				endOfDay.put(t.date(), running);
				if (t.extraordinary() || (t.amount().signum() > 0 && t.kind() != TransactionKind.INVESTMENT_YIELD)) {
					highlights.add(new Highlight(t.id(), t.date(), nameOf(t, book), t.amount(), t.extraordinary()));
				}
			}
			endOfDay.forEach((date, balance) -> days.add(new Day(date, balance)));
			// o fim do mes vale o saldo final do extrato (o que o banco diz)
			LocalDate monthEnd = m.atEndOfMonth();
			if (days.getLast().date().equals(monthEnd)) {
				days.removeLast();
			}
			days.add(new Day(monthEnd, s.closingBalance()));
			months.add(new Month(m, true, s.openingBalance(), income, outflow, s.closingBalance(),
					previous != null && s.continuesFrom(previous)));
			previous = s;
		}

		String[] parts = parse(account);
		return new Account(account, parts[0], parts[1], parts[2], last.period().atEndOfMonth(), last.closingBalance(),
				months, days, highlights);
	}

	/** "santander:0938/01.027295-4" -> {"Santander", "0938", "01.027295-4"}; outro formato -> {conta, null, null}. */
	static String[] parse(String account) {
		int colon = account.indexOf(':');
		int slash = account.indexOf('/');
		if (colon < 0 || slash < colon) {
			return new String[] { account, null, null };
		}
		String bank = account.substring(0, colon);
		bank = bank.isEmpty() ? bank : Character.toUpperCase(bank.charAt(0)) + bank.substring(1);
		return new String[] { bank, account.substring(colon + 1, slash), account.substring(slash + 1) };
	}
}
