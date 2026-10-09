package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A tela Favorecidos (ADR-0008): o nome cortado é sugerido para juntar; juntar leva as regras do outro;
 * desfazer recria o outro com os mesmos identificadores e regras.
 */
class PayeesFlowTest extends ClassificationFlowTest {

	@Test
	void mergingACutNameAndUndoingIt() {
		long checking = checking("Santander");
		long people = category("Pessoas");
		JsonNode full = pix(checking, "-10.00", "2026-08-02", "Jessica Mariena Fanfa Soares");
		JsonNode cut = pix(checking, "-20.00", "2026-08-03", "JESSICA MARIENA FANFA SOA");
		long jessica = api().post(Map.of("transactionId", full.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long other = api().post(Map.of("transactionId", cut.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long rule = createRule(Map.of("payeeId", other, "direction", "OUT", "amountMin", "20", "amountMax", "20",
				"title", "Presente")).ok().get("rule").get("id").asLong();

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == jessica).findFirst().orElseThrow();
		assertThat(list(entry.get("mergeSuggestions"))).singleElement()
			.satisfies(s -> assertThat(s.get("payeeId").asLong()).isEqualTo(other));

		JsonNode merged = api().post(Map.of("otherId", other), "/api/payees/{id}/merge", jessica).ok();
		assertThat(list(merged.get("payee").get("identifiers"))).hasSize(2);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(jessica);
		Map<String, Object> changes = new HashMap<>(Map.of("nickname", "Jessica", "defaultAccountId", people));
		api().put(changes, "/api/payees/{id}", jessica).ok();
		assertThat(counterAccount(transaction(full.get("id").asLong()))).isEqualTo(people);

		undo(api().get("/api/history?limit=1").ok().get(0).get("id").asLong()).ok();
		undo(merged.get("batchId").asLong()).ok();

		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(jessica, other);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(other);
		assertThat(pending(transaction(full.get("id").asLong()))).isTrue();
	}

	@Test
	void separatingANameSendsItsTransactionsBackToReview() {
		long checking = checking("Itaú");
		long market = category("Mercadinho");
		JsonNode a = pix(checking, "-10.00", "2026-09-02", "Norden");
		JsonNode b = pix(checking, "-20.00", "2026-09-03", "NordenBlumenau");
		long norden = api().post(Map.of("transactionId", a.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().post(Map.of("name", "NordenBlumenau"), "/api/payees/{id}/merge", norden).ok();
		api().put(new HashMap<>(Map.of("defaultAccountId", market)), "/api/payees/{id}", norden).ok();
		assertThat(counterAccount(transaction(b.get("id").asLong()))).isEqualTo(market);

		api().post(Map.of("kind", "NAME", "value", "NORDENBLUMENAU"), "/api/payees/{id}/separate", norden).ok();

		assertThat(pending(transaction(b.get("id").asLong()))).isTrue();
		assertThat(counterAccount(transaction(a.get("id").asLong()))).isEqualTo(market);
	}
}
