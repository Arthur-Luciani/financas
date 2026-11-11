package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

		correct(first.get("id").asLong(), Map.of("scope", "RULE", "accountId", sport, "title", "Futebol",
				"payeeOfTransaction", true, "rule", Map.of("direction", "OUT", "amountMin", "55.00", "amountMax", "55.00")))
			.ok();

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
		assertThat(rule.get("label").asString()).isEqualTo("Beltrano Augusto · saída · R$ 55,00 → Futebol · Esporte");
		assertThat(rule.get("followCount").asInt()).isEqualTo(3);
		assertThat(rule.get("lastMonth").asString()).isEqualTo("2026-09");
	}

	private long registeredPayees() {
		return payees().stream().filter(p -> !p.get("id").isNull()).count();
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
	void aCorrectionRuleWithoutDirectionCoversInAndOut() {
		long checking = checking("Nubank");
		long hobbies = category("Compras");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");

		correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "payeeOfTransaction", true,
				"rule", Map.of("amountMin", "10")))
			.ok();

		assertThat(rules().stream().filter(r -> r.get("rule").get("counterAccountId").asLong() == hobbies))
			.singleElement()
			.satisfies(r -> assertThat(r.get("rule").get("direction").isNull()).isTrue());
	}

	@Test
	void aCorrectionRuleThatDoesNotCoverTheTransactionIsRefused() {
		long checking = checking("Neon");
		long hobbies = category("Mercado");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");

		var refused = correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "payeeOfTransaction",
				true, "rule", Map.of("direction", "IN")));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("A condição da regra não inclui esta transação");
	}

	@Test
	void theRuleOfACorrectionBringsOnlyConditions() {
		long checking = checking("Bradesco");
		long hobbies = category("Viagem");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");
		long id = tx.get("id").asLong();

		for (Map<String, Object> action : List.of(Map.<String, Object>of("counterAccountId", hobbies),
				Map.<String, Object>of("title", "Outro"), Map.<String, Object>of("extraordinary", true),
				Map.<String, Object>of("enabled", true), Map.<String, Object>of("id", 7))) {
			var refused = correct(id, Map.of("scope", "RULE", "accountId", hobbies, "rule", action));
			assertThat(refused.status()).isEqualTo(400);
			assertThat(refused.body().get("message").asString()).startsWith("A regra da correção só traz as condições");
		}
		var both = correct(id, Map.of("scope", "RULE", "accountId", hobbies, "payeeOfTransaction", true, "rule",
				Map.of("payeeId", 1)));
		assertThat(both.status()).isEqualTo(400);
		assertThat(both.body().get("message").asString()).startsWith("Escolha o favorecido");
	}

	@Test
	void payeeOfTransactionRegistersThePayeeInTheSameChangeSetAndOneUndoRevertsBoth() {
		long checking = checking("Sofisa");
		long hobbies = category("Cursos");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Escola Nova");
		long payeesBefore = registeredPayees();

		JsonNode saved = correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies,
				"payeeOfTransaction", true, "rule", Map.of("direction", "OUT"))).ok();

		assertThat(registeredPayees()).isEqualTo(payeesBefore + 1);
		long payee = payees().stream().filter(p -> !p.get("id").isNull()).mapToLong(p -> p.get("id").asLong()).max()
			.orElseThrow();
		assertThat(rules().stream().filter(r -> r.get("rule").get("counterAccountId").asLong() == hobbies))
			.singleElement()
			.satisfies(r -> assertThat(r.get("rule").get("payeeId").asLong()).isEqualTo(payee));

		undo(saved.get("changeSetId").asLong()).ok();

		assertThat(registeredPayees()).isEqualTo(payeesBefore);
		assertThat(rules().stream().filter(r -> r.get("rule").get("counterAccountId").asLong() == hobbies)).isEmpty();
	}

	@Test
	void aCorrectionRuleOfAnotherAccountOrPayeeIsRefusedOnPreviewAndOnSave() {
		long checking = checking("Safra");
		long other = checking("Pan");
		long hobbies = category("Livros");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Livraria Alfa");
		JsonNode stranger = pix(checking, "-30.00", "2026-08-05", "PIX Padaria Beta");
		long strangerPayee = api().post(Map.of("transactionId", stranger.get("id").asLong()), "/api/payees").ok()
			.get("payee").get("id").asLong();
		long id = tx.get("id").asLong();

		for (Map<String, Object> rule : List.of(Map.<String, Object>of("accountId", other),
				Map.<String, Object>of("payeeId", strangerPayee))) {
			Map<String, Object> asked = Map.of("scope", "RULE", "accountId", hobbies, "rule", rule);
			var onSave = correct(id, asked);
			assertThat(onSave.status()).isEqualTo(400);
			assertThat(onSave.body().get("message").asString()).isEqualTo("A condição da regra não inclui esta transação");
			var onPreview = api().post(asked, "/api/transactions/{id}/correction/preview", id);
			assertThat(onPreview.status()).isEqualTo(400);
			assertThat(onPreview.body().get("message").asString()).isEqualTo("A condição da regra não inclui esta transação");
		}
	}

	@Test
	void aCorrectionRuleOnlyInThisAccountSavesThatAccountInTheRule() {
		long checking = checking("Daycoval");
		long hobbies = category("Música");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Estúdio Som");

		correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "payeeOfTransaction", true,
				"rule", Map.of("direction", "OUT", "accountId", checking)))
			.ok();

		assertThat(rules().stream().filter(r -> r.get("rule").get("counterAccountId").asLong() == hobbies))
			.singleElement()
			.satisfies(r -> assertThat(r.get("rule").get("accountId").asLong()).isEqualTo(checking));
	}

	@Test
	void aRuleOnlyForAPaymentIntermediaryIsAccepted() {
		long checking = checking("Itaú");
		long hobbies = category("Hobbies");
		JsonNode tx = pix(checking, "-80.00", "2026-08-04", "PIX Marketplace");

		correct(tx.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "payeeOfTransaction", true,
				"rule", Map.of("direction", "OUT")))
			.ok();

		JsonNode next = pix(checking, "-35.00", "2026-08-12", "PIX Marketplace");
		assertThat(counterAccount(next)).isEqualTo(hobbies);
	}

	@Test
	void switchingARuleOffKeepsItsTransactionsAndUndoSwitchesItBackOn() {
		long checking = checking("Inter");
		long transport = category("Transporte");
		long ruleId = createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber", "counterAccountId",
				transport)).ok().get("rule").get("id").asLong();
		JsonNode ride = pix(checking, "-18.90", "2026-08-06", "Uber do Brasil Tecnologia");
		assertThat(counterAccount(ride)).isEqualTo(transport);

		Map<String, Object> disabled = Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber",
				"counterAccountId", transport, "enabled", false);
		long changeSet = api().put(disabled, "/api/rules/{id}", ruleId).ok().get("changeSetId").asLong();

		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
		assertThat(pending(pix(checking, "-20.00", "2026-08-07", "Uber do Brasil Tecnologia"))).isTrue();
		undo(changeSet).ok();
		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
		assertThat(rule(ruleId).get("rule").get("enabled").asBoolean()).isTrue();
	}
}
