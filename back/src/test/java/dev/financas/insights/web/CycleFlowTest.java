package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.sources.web.SourcesFlowTest;

/**
 * O ciclo do Início (ADR-0027, itens 1 e 3) depois de uma sincronização de verdade pelo Pluggy falso:
 * chegaram = classifiquei sozinho + ficaram para você; "faltam" desce quando a pessoa revisa; sem
 * novidade, "nada novo"; e a regra criada aparece no que o Cofre aprendeu na semana.
 */
class CycleFlowTest extends SourcesFlowTest {

	private JsonNode cycle() {
		return api().get("/api/cycle").ok();
	}

	private List<JsonNode> reviewQueue() {
		return list(api().get("/api/review").ok());
	}

	private void review(long transactionId, long accountId) {
		api().post(Map.of("scope", "ONLY_THIS", "accountId", accountId), "/api/review/{id}", transactionId).ok();
	}

	@Test
	void theStoryOfASync() {
		JsonNode before = cycle();
		assertThat(before.get("state").asString()).isEqualTo("NONE");
		assertThat(before.get("arrived").asInt()).isZero();
		assertThat(list(before.get("learned"))).isEmpty();

		// o que o Cofre já sabe antes de a sincronização chegar: o débito no cartão é mercado
		long mercado = category("Mercado");
		long rule = api()
			.post(Map.of("descriptionOp", "CONTAINS", "descriptionText", "DEBITO VISA", "counterAccountId", mercado),
					"/api/rules")
			.ok()
			.get("rule")
			.get("id")
			.asLong();
		long connectionId = connect();
		sync(connectionId);

		JsonNode synced = cycle();
		int arrived = synced.get("arrived").asInt();
		int classified = synced.get("classified").asInt();
		int left = synced.get("leftForYou").asInt();
		assertThat(synced.get("state").asString()).isEqualTo("PENDING");
		assertThat(arrived).as("as 11 transações das fixtures").isEqualTo(11).isEqualTo(classified + left);
		assertThat(classified).as("os dois débitos, pela regra").isGreaterThanOrEqualTo(2);
		assertThat(synced.get("missing").asInt()).isEqualTo(left).isEqualTo(reviewQueue().size());
		JsonNode batch = list(api().get("/api/history").ok().get("batches")).stream()
			.filter(b -> b.get("id").asLong() == synced.get("batchId").asLong())
			.findFirst()
			.orElseThrow();
		assertThat(batch.get("cause").asString()).isEqualTo("SYNC");
		assertThat(batch.get("summary").asString()).startsWith("Sincronização: " + arrived + " novas");
		assertThat(list(synced.get("learned"))).singleElement().satisfies(item -> {
			assertThat(item.get("kind").asString()).isEqualTo("RULE_NEW");
			assertThat(item.get("rule").get("id").asLong()).isEqualTo(rule);
			assertThat(item.get("rule").get("descriptionText").asString()).isEqualTo("DEBITO VISA");
		});
		assertThat(synced.get("learnedTotal").asInt()).isEqualTo(1);

		List<JsonNode> queue = reviewQueue();
		review(queue.getFirst().get("transaction").get("id").asLong(), mercado);

		JsonNode afterOne = cycle();
		assertThat(afterOne.get("missing").asInt()).isEqualTo(left - 1).isEqualTo(reviewQueue().size());
		assertThat(afterOne.get("arrived").asInt()).isEqualTo(arrived);
		assertThat(afterOne.get("classified").asInt()).isEqualTo(classified);
		assertThat(afterOne.get("leftForYou").asInt()).isEqualTo(left);
		assertThat(afterOne.get("batchId").asLong()).isEqualTo(synced.get("batchId").asLong());

		for (JsonNode item : reviewQueue()) {
			review(item.get("transaction").get("id").asLong(), mercado);
		}
		JsonNode upToDate = cycle();
		assertThat(upToDate.get("state").asString()).isEqualTo("UP_TO_DATE");
		assertThat(upToDate.get("missing").asInt()).isZero();

		CLOCK.advance(Duration.ofHours(2));
		sync(connectionId);

		JsonNode nothingNew = cycle();
		assertThat(nothingNew.get("state").asString()).isEqualTo("NOTHING_NEW");
		assertThat(nothingNew.get("lastNewsAt").asString()).isEqualTo(synced.get("lastNewsAt").asString());
		assertThat(nothingNew.get("lastSyncAt").asString()).isEqualTo(NOW.plus(Duration.ofHours(2)).toString());
		assertThat(nothingNew.get("arrived").asInt()).isEqualTo(arrived);

		// a categoria padrão ensinada pela sidebar entra no aprendido; desfeita, sai
		long lanches = category("Lanches");
		long lanchonete = transactionOf(checkingAccount(connectionId), 11).get("id").asLong();
		long batchId = api()
			.post(Map.of("scope", "PAYEE", "accountId", lanches), "/api/transactions/{id}/correction", lanchonete)
			.ok()
			.get("batchId")
			.asLong();

		JsonNode learned = cycle().get("learned").get(0);
		assertThat(learned.get("kind").asString()).isEqualTo("DEFAULT_CATEGORY");
		assertThat(learned.get("payeeName").asString()).isNotBlank();
		assertThat(learned.get("accountId").asLong()).isEqualTo(lanches);

		api().post(null, "/api/history/{id}/undo", batchId).ok();

		assertThat(list(cycle().get("learned"))).extracting(item -> item.get("kind").asString())
			.doesNotContain("DEFAULT_CATEGORY");
	}
}
