package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O estorno pareado (ADR-0014, item 6): a devolução marcada pela fonte junta sozinha com a saída que
 * ela anula, mesmo já classificada por regra; desfazer volta as duas.
 */
class RefundFlowTest extends ClassificationFlowTest {

	@Test
	void theReversalIsJoinedWithTheOutflowItCancels() {
		long checking = checking("Santander");
		long food = category("Lanches");
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja do Zé", "counterAccountId", food)).ok();
		JsonNode sent = pix(checking, "-22.57", "2026-08-05", "Loja do Zé");
		assertThat(counterAccount(sent)).isEqualTo(food);

		var response = api().post(Map.of("accountId", checking, "amount", "22.57", "postedOn", "2026-08-07", "channel",
				"REVERSAL", "description", "PIX DEVOLVIDO", "counterparty", Map.of("name", "LOJA DO ZE")),
				"/api/transactions").ok();
		JsonNode reversal = response.get("transaction");

		assertThat(list(reversal.get("entries"))).hasSize(2)
			.allSatisfy(entry -> assertThat(entry.get("role").asString()).isEqualTo("FACT"));
		assertThat(reversal.get("source").asString()).isEqualTo("AUTO");
		assertThat(reversal.get("date").asString()).isEqualTo("2026-08-05");
		assertThat(natures(reversal)).containsExactly("REVERSAL");
		assertThat(api().get("/api/transactions/{id}", sent.get("id").asLong()).status()).isEqualTo(404);

		undo(response.get("changeSetId").asLong()).ok();

		assertThat(counterAccount(transaction(sent.get("id").asLong()))).isEqualTo(food);
		assertThat(api().get("/api/transactions/{id}", reversal.get("id").asLong()).status()).isEqualTo(404);
	}

	@Test
	void withoutThePairTheReversalWaitsForReview() {
		long checking = checking("Itaú");

		JsonNode back = record(checking, "10.00", "2026-08-07", "REVERSAL", "PIX DEVOLVIDO", Map.of("name", "Outra"));

		assertThat(pending(back)).isTrue();
	}
}
