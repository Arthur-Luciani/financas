package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O Pix de quem deve (ADR-0048, itens 5 e 6): mandar à mão a entrada para a conta a receber cadastra o favorecido e a
 * regra, e {@code GET /api/receivables} diz quanto falta cada devedor pagar.
 */
class ReceivablePixFlowTest extends ClassificationFlowTest {

	private JsonNode person(long account, String amount, String date, String name, String document) {
		Map<String, Object> counterparty = new HashMap<>();
		counterparty.put("name", name);
		counterparty.put("personType", "INDIVIDUAL");
		if (document != null) {
			counterparty.put("document", document);
		}
		return record(account, amount, date, "PIX", amount.startsWith("-") ? "PIX ENVIADO" : "PIX RECEBIDO",
				counterparty);
	}

	/** Divide uma saída de 90 e devolve a conta do devedor (60 a receber). */
	private long owedBy(long checking, long food, String debtor, String date) {
		JsonNode pizza = person(checking, "-90.00", date, "Pizzaria", null);
		api().post(Map.of("categoryId", food, "mine", "30.00", "debtors",
				List.of(Map.of("name", debtor, "amount", "60.00"))), "/api/transactions/{id}/split-bill",
				pizza.get("id").asLong()).ok();
		return list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("name").asString().equals(debtor))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
	}

	private JsonNode toTheDebtor(long id, long debtor) {
		return correct(id, Map.of("scope", "ONLY_THIS", "accountId", debtor)).ok();
	}

	private List<JsonNode> rulesTo(long account) {
		return rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> rule.path("counterAccountId").asLong(-1) == account)
			.toList();
	}

	private JsonNode receivable(String name) {
		return list(api().get("/api/receivables").ok().get("debtors")).stream()
			.filter(d -> d.get("name").asString().equals(name))
			.findFirst()
			.orElse(null);
	}

	@Test
	void aPixSentByHandToTheDebtorRegistersThePayeeAndTheEntryRuleAndTheNextOneFollowsIt() {
		long checking = checking("Santander");
		long debtor = owedBy(checking, category("Jantares A"), "Ana e Bruno", "2026-09-10");
		JsonNode pix = person(checking, "20.00", "2026-09-20", "Ana Souza", "12345678901");

		JsonNode result = toTheDebtor(pix.get("id").asLong(), debtor);

		assertThat(rulesTo(debtor)).singleElement().satisfies(rule -> {
			assertThat(rule.get("direction").asString()).isEqualTo("IN");
			assertThat(rule.path("payeeId").isNull()).isFalse();
		});
		assertThat(result.toString()).contains("MANUAL");
		JsonNode later = person(checking, "40.00", "2026-09-25", "ANA S SOUZA", "12345678901");
		assertThat(pending(later)).isFalse();
		assertThat(counterAccount(later)).isEqualTo(debtor);
		assertThat(receivable("Ana e Bruno")).isNull();
	}

	@Test
	void doesNotDuplicateTheRuleNorCreateOneForAnOutgoingOrForAPixWithoutCounterparty() {
		long checking = checking("Itaú");
		long debtor = owedBy(checking, category("Jantares B"), "Carla", "2026-09-10");
		toTheDebtor(person(checking, "10.00", "2026-09-11", "Carla Dias", "98765432100").get("id").asLong(), debtor);
		toTheDebtor(person(checking, "5.00", "2026-09-12", "Carla Dias", "98765432100").get("id").asLong(), debtor);
		assertThat(rulesTo(debtor)).hasSize(1);

		JsonNode out = person(checking, "-15.00", "2026-09-13", "Dora Lima", "11122233344");
		toTheDebtor(out.get("id").asLong(), debtor);
		assertThat(rulesTo(debtor)).hasSize(1);

		JsonNode anonymous = record(checking, "7.00", "2026-09-14", "PIX", "PIX RECEBIDO", null);
		toTheDebtor(anonymous.get("id").asLong(), debtor);
		assertThat(rulesTo(debtor)).hasSize(1);
		assertThat(counterAccount(transaction(anonymous.get("id").asLong()))).isEqualTo(debtor);
	}

	@Test
	void twoPeopleSentToTheSameAccountGetTwoRules() {
		long checking = checking("Nubank");
		long debtor = owedBy(checking, category("Jantares C"), "Eva e Fábio", "2026-09-10");

		toTheDebtor(person(checking, "30.00", "2026-09-11", "Eva Reis", "55566677788").get("id").asLong(), debtor);
		toTheDebtor(person(checking, "30.00", "2026-09-12", "Fábio Reis", "99900011122").get("id").asLong(), debtor);

		assertThat(rulesTo(debtor)).hasSize(2);
	}

	@Test
	void listsTheOpenBalancesBiggestFirstWithTheTotalAndShowsWhatYouOweAsNegative() {
		long checking = checking("Inter");
		long food = category("Jantares D");
		long gil = owedBy(checking, food, "Gil", "2026-09-10");
		owedBy(checking, food, "Hugo", "2026-09-11");
		toTheDebtor(person(checking, "25.00", "2026-09-12", "Gil Neto", "10120230344").get("id").asLong(), gil);
		long ivo = owedBy(checking, food, "Ivo", "2026-09-13");
		toTheDebtor(person(checking, "80.00", "2026-09-14", "Ivo Alves", "20230340455").get("id").asLong(), ivo);

		JsonNode all = api().get("/api/receivables").ok();

		assertThat(receivable("Gil").get("balance").decimalValue()).isEqualByComparingTo("35.00");
		assertThat(receivable("Gil").get("lastMovement").asString()).isEqualTo("2026-09-12");
		assertThat(receivable("Hugo").get("balance").decimalValue()).isEqualByComparingTo("60.00");
		assertThat(receivable("Ivo").get("balance").decimalValue()).isEqualByComparingTo("-20.00");
		List<java.math.BigDecimal> balances = list(all.get("debtors")).stream().map(d -> d.get("balance").decimalValue()).toList();
		assertThat(balances).isSortedAccordingTo(java.util.Comparator.reverseOrder());
		assertThat(all.get("total").decimalValue())
			.isEqualByComparingTo(balances.stream().reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
	}

	@Test
	void aSettledDebtorLeavesTheList() {
		long checking = checking("Bradesco");
		long jo = owedBy(checking, category("Jantares E"), "Jô", "2026-09-10");
		assertThat(receivable("Jô")).isNotNull();

		toTheDebtor(person(checking, "60.00", "2026-09-15", "Jô Pires", "30340450566").get("id").asLong(), jo);

		assertThat(receivable("Jô")).isNull();
	}

	// O favorecido de quem tem documento já nasce com o lançamento (fora da alteração); a alteração desfaz a regra e a conta.
	@Test
	void undoingTheCorrectionRemovesTheRuleAndTheClassification() {
		long checking = checking("Caixa");
		long debtor = owedBy(checking, category("Jantares F"), "Kiko", "2026-09-10");
		JsonNode pix = person(checking, "20.00", "2026-09-20", "Kiko Melo", "40450560677");
		long changeSet = correct(pix.get("id").asLong(), Map.of("scope", "ONLY_THIS", "accountId", debtor)).ok()
			.get("changeSetId")
			.asLong();
		assertThat(rulesTo(debtor)).hasSize(1);

		undo(changeSet).ok();


		assertThat(rulesTo(debtor)).isEmpty();
		assertThat(counterAccount(transaction(pix.get("id").asLong()))).isNotEqualTo(debtor);
	}

	@Test
	void theMotherAccountAndArchivedDebtorsDoNotAppear() {
		long checking = checking("C6");
		long lia = owedBy(checking, category("Jantares G"), "Lia", "2026-09-10");
		assertThat(receivable("A receber")).isNull();
		assertThat(receivable("Lia")).isNotNull();

		api().patch(Map.of("archived", true), "/api/accounts/{id}", lia).ok();

		assertThat(receivable("Lia")).isNull();
	}
}
