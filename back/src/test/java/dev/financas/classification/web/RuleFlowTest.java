package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A regra com valor (ADR-0008): o Pix de R$ 55 para o Beltrano é o futebol, o churrasco de R$ 120 para
 * ele não; o próximo futebol já chega classificado.
 */
class RuleFlowTest extends ClassificationFlowTest {

	@Test
	void footballIsFiftyFiveAndTheBarbecueIsNot() {
		long checking = checking("Santander");
		long sport = category("Esporte");
		JsonNode first = pixToPerson(checking, "-55.00", "2026-08-04", "Beltrano Augusto");
		JsonNode second = pixToPerson(checking, "-55.00", "2026-08-11", "Beltrano Augusto");
		JsonNode barbecue = pixToPerson(checking, "-120.00", "2026-08-15", "Beltrano Augusto");
		assertThat(queue("2026-08")).allSatisfy(item -> assertThat(item.get("remember").asBoolean()).isFalse());

		JsonNode decision = review(first.get("id").asLong(),
				Map.of("scope", "AMOUNT", "accountId", sport, "title", "Futebol")).ok();

		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second.get("id").asLong());
		JsonNode secondNow = transaction(second.get("id").asLong());
		assertThat(counterAccount(secondNow)).isEqualTo(sport);
		assertThat(secondNow.get("source").asString()).isEqualTo("RULE");
		assertThat(resolution(second.get("id").asLong()).get("name").asString()).isEqualTo("Futebol");
		assertThat(pending(transaction(barbecue.get("id").asLong()))).isTrue();
		assertThat(resolution(barbecue.get("id").asLong()).get("name").asString()).isEqualTo("Beltrano Augusto");

		JsonNode next = pixToPerson(checking, "-55.00", "2026-09-01", "BELTRANO AUGUSTO");
		assertThat(counterAccount(next)).isEqualTo(sport);
		assertThat(next.get("source").asString()).isEqualTo("RULE");

		long ruleId = resolution(next.get("id").asLong()).get("accountRuleId").asLong();
		JsonNode rule = rule(ruleId);
		// sem apelido, o favorecido aparece pelo nome normalizado
		assertThat(rule.get("label").asString()).isEqualTo("BELTRANO AUGUSTO · saída · R$ 55,00 → Futebol · Esporte");
		assertThat(rule.get("followCount").asInt()).isEqualTo(3);
		assertThat(rule.get("lastMonth").asString()).isEqualTo("2026-09");
	}

	private JsonNode rule(long id) {
		return rules().stream().filter(r -> r.get("rule").get("id").asLong() == id).findFirst().orElseThrow();
	}

	@Test
	void aSavedRuleAlwaysComesBackWithItsIdPriorityAndSwitches() {
		long hobbies = category("Lazer");

		JsonNode created = createRule(Map.of("id", 999, "priority", 42, "counterpartyOp", "CONTAINS",
				"counterpartyText", "futebol", "counterAccountId", hobbies)).ok().get("rule");

		// id e priority de entrada são ignorados; enabled e extraordinary ausentes valem ligada e rotina
		assertThat(created.get("id").asLong()).isNotEqualTo(999);
		assertThat(created.get("priority").isInt()).isTrue();
		assertThat(created.get("priority").asInt()).isNotEqualTo(42);
		assertThat(created.get("enabled").asBoolean()).isTrue();
		assertThat(created.get("extraordinary").asBoolean()).isFalse();
	}

	@Test
	void aRuleOnlyForAGenericPayeeIsRefused() {
		long checking = checking("Itaú");
		long hobbies = category("Hobbies");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");

		var refused = correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "rule",
				Map.of("byPayee", true)));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString())
			.isEqualTo("Favorecido com nome genérico agrega compras diferentes: acrescente uma condição (valor, descrição…)");
	}

	@Test
	void theResolutionSaysWhetherThePayeeIsGeneric() {
		long checking = checking("Bradesco");
		JsonNode generic = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");
		JsonNode shop = pix(checking, "-30.00", "2026-08-05", "Padaria do Zé");

		assertThat(resolution(generic.get("id").asLong()).get("genericPayee").asBoolean()).isTrue();
		assertThat(resolution(shop.get("id").asLong()).get("genericPayee").asBoolean()).isFalse();
	}

	@Test
	void editingADisabledRuleSendsItsTransactionsBackAndUndoRestoresIt() {
		long checking = checking("Inter");
		long transport = category("Transporte");
		long ruleId = createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber", "counterAccountId",
				transport)).ok().get("rule").get("id").asLong();
		JsonNode ride = pix(checking, "-18.90", "2026-08-06", "Uber do Brasil Tecnologia");
		assertThat(counterAccount(ride)).isEqualTo(transport);

		Map<String, Object> disabled = Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber",
				"counterAccountId", transport, "enabled", false);
		long batch = api().put(disabled, "/api/rules/{id}", ruleId).ok().get("batchId").asLong();

		assertThat(pending(transaction(ride.get("id").asLong()))).isTrue();
		undo(batch).ok();
		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
		assertThat(rule(ruleId).get("rule").get("enabled").asBoolean()).isTrue();
	}
}
