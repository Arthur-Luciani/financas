package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A prévia (ADR-0012, item 5): o que muda, a regra acima que esconde a nova, as manuais que ela casa;
 * "pôr acima" e "adotar" no salvar.
 */
class PreviewFlowTest extends ClassificationFlowTest {

	@Test
	void theRuleAboveShadowsTheNewOneUntilItGoesAboveAndTheManualOnesAreAdopted() {
		long checking = checking("Santander");
		long people = category("Pessoas");
		long sport = category("Esporte");
		long hobbies = category("Hobbies");
		long everything = createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "BELTRANO",
				"counterAccountId", people)).ok().get("rule").get("id").asLong();
		JsonNode game = pixToPerson(checking, "-55.00", "2026-08-04", "Beltrano Augusto");
		JsonNode manual = pixToPerson(checking, "-55.00", "2026-08-11", "Beltrano Augusto");
		correct(manual.get("id").asLong(), Map.of("accountId", hobbies)).ok();
		assertThat(counterAccount(game)).isEqualTo(people);

		// a sidebar, a partir do jogo: a regra que ele segue é editada no lugar; nova, com outra condição
		Map<String, Object> asked = new HashMap<>(Map.of("scope", "RULE", "accountId", sport, "title", "Futebol",
				"rule", Map.of("counterpartyOp", "IS", "counterpartyText", "Beltrano Augusto", "amountMin", "55",
						"amountMax", "55")));
		JsonNode preview = previewCorrection(game.get("id").asLong(), asked);

		// edita no lugar a regra que o jogo segue: ela deixa de pegar "tudo do Beltrano"
		assertThat(preview.get("draftId").asLong()).isEqualTo(everything);
		assertThat(preview.get("matchCount").asInt()).isEqualTo(2);
		assertThat(list(preview.get("manual"))).singleElement()
			.satisfies(m -> assertThat(m.get("transactionId").asLong()).isEqualTo(manual.get("id").asLong()));
		// o jogo muda de conta e de nome; a manual só de nome (a regra dá nome mesmo à manual)
		assertThat(list(preview.get("changes"))).hasSize(2).allSatisfy(change -> {
			assertThat(change.get("nameAfter").asString()).isEqualTo("Futebol");
			boolean isGame = change.get("transactionId").asLong() == game.get("id").asLong();
			assertThat(change.get("accountAfter").asLong()).isEqualTo(isGame ? sport : hobbies);
		});

		// a regra geral de novo, abaixo de uma de valor que ela esconde (as duas com duas condições: com mais
		// condições a de valor passaria na frente, ADR-0036)
		long general = createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "BELTRANO", "direction",
				"OUT", "counterAccountId", people)).ok().get("rule").get("id").asLong();
		Map<String, Object> footballRule = Map.of("counterpartyOp", "IS", "counterpartyText", "Beltrano Augusto",
				"amountMin", "55", "amountMax", "55", "title", "Futebol", "counterAccountId", sport);
		long football = createRule(footballRule).ok().get("rule").get("id").asLong();
		api().put(Map.of("ids", List.of(general, football, everything)), "/api/rules/order").ok();

		Map<String, Object> edited = new HashMap<>(footballRule);
		edited.put("id", football);
		JsonNode shadowed = api().post(Map.of("rule", edited), "/api/rules/preview").ok();

		assertThat(list(shadowed.get("shadowedBy"))).singleElement().satisfies(r -> {
			assertThat(r.get("ruleId").asLong()).isEqualTo(general);
			assertThat(r.get("label").asString()).isEqualTo("nome contém BELTRANO · saída → Pessoas");
		});

		// salvar pela sidebar: o jogo segue a geral, que é editada no lugar; a manual é adotada
		Map<String, Object> save = new HashMap<>(asked);
		save.put("adopt", Set.of(manual.get("id").asLong()));
		JsonNode saved = correct(game.get("id").asLong(), save).ok();

		assertThat(counterAccount(saved.get("transaction"))).isEqualTo(sport);
		assertThat(saved.get("resolution").get("accountRuleId").asLong()).isEqualTo(general);
		JsonNode adopted = transaction(manual.get("id").asLong());
		assertThat(adopted.get("source").asString()).isEqualTo("RULE");
		assertThat(counterAccount(adopted)).isEqualTo(sport);
	}

	@Test
	void aNewRuleFromTheSidebarCanGoRightAboveAnother() {
		long checking = checking("Inter");
		long bakery = category("Padaria");
		long other = category("Outros");
		// a regra nova entra no topo: criadas nesta ordem, "top" fica acima de "below"; as três com duas condições
		// (a da sidebar leva a direção da transação), porque "pôr acima" só vale dentro da mesma especificidade
		long below = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Coisa", "direction", "OUT",
				"counterAccountId", other)).ok().get("rule").get("id").asLong();
		long top = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Nada", "direction", "OUT",
				"counterAccountId", other)).ok().get("rule").get("id").asLong();
		JsonNode bread = pix(checking, "-9.00", "2026-08-08", "Padaria Pão Quente");

		JsonNode saved = correct(bread.get("id").asLong(), Map.of("scope", "RULE", "accountId", bakery, "aboveRuleId",
				below, "rule", Map.of("counterpartyOp", "STARTS_WITH", "counterpartyText", "PADARIA", "direction", "OUT"))).ok();

		long created = saved.get("resolution").get("accountRuleId").asLong();
		List<Long> order = rules().stream().map(r -> r.get("rule").get("id").asLong()).toList();
		assertThat(order.indexOf(created)).isEqualTo(order.indexOf(below) - 1);
		assertThat(order.indexOf(top)).isLessThan(order.indexOf(created));
		assertThat(counterAccount(saved.get("transaction"))).isEqualTo(bakery);
	}

	@Test
	void thePreviewAsksForTheRuleWhenItIsMissingAndTreatsAMissingDeleteAsFalse() {
		var refused = api().post(Map.of("delete", true), "/api/rules/preview");
		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Informe a regra");

		var noId = api().post(Map.of("rule", Map.of("direction", "OUT"), "delete", true), "/api/rules/preview");
		assertThat(noId.status()).isEqualTo(400);
		assertThat(noId.body().get("message").asString()).isEqualTo("Informe a regra a excluir");

		long coffee = category("Cafeteria da prévia");
		var created = api().post(Map.of("rule", Map.of("counterpartyOp", "IS", "counterpartyText", "Nada",
				"counterAccountId", coffee)), "/api/rules/preview");
		assertThat(created.status()).isEqualTo(200);
		assertThat(created.body().get("matchCount").asInt()).isZero();
	}

	@Test
	void deletingARuleListsApartWhatWouldGoBackToReviewAndLeavesItWhereItIs() {
		long checking = checking("Itaú");
		long transport = category("Transporte");
		long rule = createRule(Map.of("counterpartyOp", "STARTS_WITH", "counterpartyText", "UBER", "counterAccountId",
				transport)).ok().get("rule").get("id").asLong();
		JsonNode ride = pix(checking, "-18.90", "2026-08-06", "Uber do Brasil");

		JsonNode preview = api().post(Map.of("rule", Map.of("id", rule, "direction", "OUT"), "delete", true),
				"/api/rules/preview").ok();

		assertThat(list(preview.get("changes"))).isEmpty();
		assertThat(list(preview.get("classified"))).singleElement().satisfies(change -> {
			assertThat(change.get("transactionId").asLong()).isEqualTo(ride.get("id").asLong());
			assertThat(change.get("pendingAfter").asBoolean()).isTrue();
		});
		assertThat(list(preview.get("takenFrom"))).singleElement()
			.satisfies(r -> assertThat(r.get("ruleId").asLong()).isEqualTo(rule));

		long changeSet = api().delete("/api/rules/{id}", rule).ok().get("changeSetId").asLong();
		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
		undo(changeSet).ok();
		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
	}
}
