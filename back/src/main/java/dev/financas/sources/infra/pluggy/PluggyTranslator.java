package dev.financas.sources.infra.pluggy;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * A camada de tradução do Pluggy (o anticorruption layer do ADR-0014, item 8): item, conta e
 * transação do Pluggy para o vocabulário do Livro. O vocabulário do Pluggy (operationType,
 * paymentData, merchant) fica aqui; o original fica no registro de origem.
 *
 * O que os dados reais do Santander pelo Meu Pluggy mostraram (R4, handoff): a contraparte é o
 * {@code receiver} na saída e o {@code payer} na entrada (o outro lado é o próprio usuário); o nome
 * muitas vezes só está na descrição, depois de dois ou mais espaços ("PIX RECEBIDO   Fulano"); na
 * compra no débito a descrição traz a data da compra antes do nome ("07/09 MERCADO"); o Pix
 * devolvido é um {@code PIX} com a descrição "PIX DEVOLVIDO".
 */
public class PluggyTranslator {

	/** O Pluggy data tudo em UTC; o dia do lançamento é o do Brasil. */
	public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

	private static final Map<String, Channel> BY_OPERATION_TYPE = Map.ofEntries(Map.entry("PIX", Channel.PIX),
			Map.entry("TED", Channel.TED), Map.entry("DOC", Channel.TED),
			Map.entry("TRANSFERENCIA_MESMA_INSTITUICAO", Channel.TED), Map.entry("PORTABILIDADE_SALARIO", Channel.TED),
			Map.entry("FOLHA_PAGAMENTO", Channel.TED), Map.entry("BOLETO", Channel.BOLETO),
			Map.entry("CONVENIO_ARRECADACAO", Channel.BOLETO), Map.entry("CARTAO", Channel.DEBIT),
			Map.entry("TARIFA_SERVICOS_AVULSOS", Channel.FEE), Map.entry("ENCARGOS_JUROS", Channel.FEE),
			Map.entry("TARIFA", Channel.FEE), Map.entry("SAQUE", Channel.WITHDRAWAL),
			Map.entry("DEPOSITO", Channel.DEPOSIT), Map.entry("RENDIMENTO_APLIC_FINANCEIRA", Channel.YIELD),
			Map.entry("ESTORNO", Channel.REVERSAL));

	private static final Map<String, Channel> BY_PAYMENT_METHOD = Map.of("PIX", Channel.PIX, "TED", Channel.TED,
			"BOLETO", Channel.BOLETO);

	/** "PIX DEVOLVIDO", "ESTORNO …": a devolução que a classificação junta com a saída (ADR-0017). */
	private static final Pattern REVERSAL = Pattern.compile("^(PIX DEVOLVIDO|DEVOLUCAO|ESTORNO)\\b");

	/** O que vem depois do texto fixo do banco: dois ou mais espaços. */
	private static final Pattern SEPARATOR = Pattern.compile("\\s{2,}");

	/** A data da compra no débito, antes do nome ("07/09 MERCADO"). */
	private static final Pattern PURCHASE_DATE = Pattern.compile("^\\d{2}/\\d{2}\\s+");

	public SourceItem item(JsonNode item) {
		String status = text(item, "status");
		Instant updatedAt = instant(item, "lastUpdatedAt");
		return switch (status == null ? "" : status) {
			case "UPDATED" -> new SourceItem(ConnectionStatus.OK, null, updatedAt);
			case "UPDATING" -> new SourceItem(ConnectionStatus.UPDATING, null, updatedAt);
			case "LOGIN_ERROR", "WAITING_USER_INPUT" -> new SourceItem(ConnectionStatus.LOGIN_ERROR,
					"O Pluggy não conseguiu entrar no banco: reconecte a conta no Meu Pluggy", updatedAt);
			default -> new SourceItem(ConnectionStatus.OUTDATED,
					"A última atualização do Pluggy falhou; os dados podem estar desatualizados", updatedAt);
		};
	}

	public SourceAccount account(JsonNode account) {
		return new SourceAccount(text(account, "id"), kind(text(account, "type"), text(account, "subtype")),
				text(account, "name"), null, text(account, "number"), decimal(account.path("balance")));
	}

	/**
	 * Traduz uma transação do Pluggy para a da fonte.
	 *
	 * @return nulo se a transação não vira lançamento (valor zero)
	 */
	public SourceTransaction transaction(JsonNode tx) {
		BigDecimal amount = decimal(tx.path("amount"));
		if (amount == null || amount.signum() == 0) {
			return null;
		}
		String description = text(tx, "description");
		JsonNode payment = tx.path("paymentData");
		Channel channel = channel(text(tx, "operationType"), text(payment, "paymentMethod"), description);
		EntryStatus status = "PENDING".equals(text(tx, "status")) ? EntryStatus.PENDING : EntryStatus.POSTED;
		return new SourceTransaction(text(tx, "id"), text(tx, "providerId"), text(tx, "accountId"), amount,
				LocalDate.ofInstant(instant(tx, "date"), ZONE), status, channel, collapse(description),
				counterparty(tx, amount, description), text(payment, "reason"));
	}

	private static AccountKind kind(String type, String subtype) {
		if ("BANK".equals(type)) {
			return "SAVINGS_ACCOUNT".equals(subtype) ? AccountKind.SAVINGS : AccountKind.CHECKING;
		}
		return "CREDIT".equals(type) ? AccountKind.CREDIT_CARD : AccountKind.OTHER;
	}

	private static Channel channel(String operationType, String paymentMethod, String description) {
		if (description != null && REVERSAL.matcher(plain(description)).find()) {
			return Channel.REVERSAL;
		}
		Channel byOperation = operationType == null ? null : BY_OPERATION_TYPE.get(operationType);
		if (byOperation != null) {
			return byOperation;
		}
		return paymentMethod == null ? Channel.OTHER : BY_PAYMENT_METHOD.getOrDefault(paymentMethod, Channel.OTHER);
	}

	/**
	 * O outro lado: o recebedor na saída, o pagador na entrada; sem ele, o estabelecimento; o nome
	 * que faltar sai da descrição.
	 */
	private static ReportedCounterparty counterparty(JsonNode tx, BigDecimal amount, String description) {
		JsonNode side = tx.path("paymentData").path(amount.signum() < 0 ? "receiver" : "payer");
		JsonNode merchant = tx.path("merchant");
		String nameFromDescription = nameIn(description);
		if (side.isObject()) {
			JsonNode document = side.path("documentNumber");
			String name = firstText(text(side, "name"), nameFromDescription);
			String digits = digits(text(document, "value"));
			CounterpartyAccount account = counterpartyAccount(side);
			if (name != null || digits != null || account != null) {
				return new ReportedCounterparty(name, digits, personType(text(document, "type")), account);
			}
		}
		if (merchant.isObject()) {
			return new ReportedCounterparty(firstText(text(merchant, "businessName"), nameFromDescription),
					digits(text(merchant, "cnpj")), PersonType.COMPANY, null);
		}
		return nameFromDescription == null ? null : new ReportedCounterparty(nameFromDescription, null, null, null);
	}

	private static CounterpartyAccount counterpartyAccount(JsonNode side) {
		String bank = text(side, "routingNumber");
		String branch = text(side, "branchNumber");
		String number = text(side, "accountNumber");
		return bank == null && branch == null && number == null ? null : new CounterpartyAccount(bank, branch, number);
	}

	private static PersonType personType(String documentType) {
		if ("CPF".equals(documentType)) {
			return PersonType.INDIVIDUAL;
		}
		return "CNPJ".equals(documentType) ? PersonType.COMPANY : null;
	}

	/** O nome na descrição: o que vem depois do texto fixo do banco, sem a data da compra. */
	private static String nameIn(String description) {
		if (description == null) {
			return null;
		}
		String[] parts = SEPARATOR.split(description.strip(), 2);
		if (parts.length < 2) {
			return null;
		}
		String name = collapse(PURCHASE_DATE.matcher(parts[1]).replaceFirst(""));
		return name == null || name.isEmpty() ? null : name;
	}

	/** Maiúsculas e sem acento, para reconhecer o texto fixo do banco. */
	private static String plain(String text) {
		return Normalizer.normalize(text.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
	}

	private static String collapse(String text) {
		return text == null ? null : text.strip().replaceAll("\\s+", " ");
	}

	private static String digits(String document) {
		if (document == null) {
			return null;
		}
		String digits = document.replaceAll("\\D", "");
		return digits.isEmpty() ? null : digits;
	}

	private static String firstText(String first, String second) {
		return first != null ? first : second;
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (!value.isString()) {
			return null;
		}
		String text = value.asString().strip();
		return text.isEmpty() ? null : text;
	}

	private static BigDecimal decimal(JsonNode value) {
		return value.isNumber() ? value.decimalValue() : null;
	}

	private static Instant instant(JsonNode node, String field) {
		String text = text(node, field);
		return text == null ? null : Instant.parse(text);
	}
}
