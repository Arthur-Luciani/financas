package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;

/**
 * Desfazer uma decisão depois de a fonte revisar o fato (ADR-0014: fato e decisão não se misturam):
 * a revisão não bloqueia, e o desfazer leva de volta só a decisão. Uma decisão posterior na mesma
 * transação continua bloqueando, e só ela aparece como o que desfazer antes.
 */
class UndoAfterSyncFlowTest extends SourcesFlowTest {

	@Test
	void theRevisedFactStaysAndOnlyTheLaterDecisionBlocks() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		long lanches = category("Lanches");
		long padaria = category("Padaria");
		long transactionId = transactionOf(accountId, 11).get("id").asLong();
		long first = classify(transactionId, lanches);
		syncWithThePendingPostedUnderAnotherId(connectionId);
		long second = classify(transactionId, padaria);

		Response conflict = undo(first);

		assertThat(conflict.status()).isEqualTo(409);
		assertThat(conflict.body().get("message").asString())
			.isEqualTo("Algo desta alteração mudou depois. Desfaça antes: Classificar: Padaria");
		assertThat(list(conflict.body().get("conflicts"))).extracting(b -> b.get("id").asLong())
			.containsExactly(second);

		undo(second).ok();
		undo(first).ok();

		JsonNode after = api().get("/api/transactions/{id}", transactionId).ok();
		assertThat(after.get("pending").asBoolean()).isTrue();
		JsonNode fact = list(after.get("entries")).getFirst();
		assertThat(fact.get("status").asString()).as("o fato fica o da fonte").isEqualTo("POSTED");
		assertThat(fact.get("amount").decimalValue()).isEqualByComparingTo("-20.10");
		assertThat(list(after.get("entries")).stream().filter(e -> e.get("role").asString().equals("COUNTER")))
			.singleElement()
			.satisfies(counter -> {
				assertThat(counter.get("amount").decimalValue()).isEqualByComparingTo("20.10");
				assertThat(counter.get("status").asString()).isEqualTo("POSTED");
			});
	}

	private long classify(long transactionId, long accountId) {
		return api().post(Map.of("accountId", accountId), "/api/transactions/{id}/classify", transactionId)
			.ok()
			.get("changeSetId")
			.asLong();
	}

	private Response undo(long changeSetId) {
		return api().post(null, "/api/history/{id}/undo", changeSetId);
	}
}
