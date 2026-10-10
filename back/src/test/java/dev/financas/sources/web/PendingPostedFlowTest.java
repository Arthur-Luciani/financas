package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * O pendente classificado que a fonte efetiva com outro id (ADR-0014, item 10): a conciliação casa
 * os dois e a classificação sobrevive. Sem o {@code providerId} (o Meu Pluggy não manda), o casamento
 * é por conta, valor, data e contraparte.
 */
class PendingPostedFlowTest extends SourcesFlowTest {

	@Test
	void aClassifiedPendingThatIsPostedWithAnotherIdKeepsItsClassification() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		long lanches = category("Lanches");
		JsonNode pending = transactionOf(accountId, 11);
		long transactionId = pending.get("id").asLong();
		long factId = factOf(accountId, 11).get("id").asLong();
		api().post(Map.of("accountId", lanches), "/api/transactions/{id}/classify", transactionId).ok();

		// o Pluggy recria o pendente efetivado, com outro id, no dia seguinte e com centavos a mais
		ObjectNode posted = PluggyFixtures.transaction(11);
		posted.put("id", "7e000000-0000-4000-8000-000000000012");
		posted.put("status", "POSTED");
		posted.put("amount", new java.math.BigDecimal("-20.10"));
		posted.put("date", "2026-10-09T13:00:00.000Z");
		List<ObjectNode> now = new ArrayList<>(fixturesWithout(11));
		now.add(posted);
		PLUGGY.transactions(now);
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:00:00Z"));

		JsonNode result = sync(connectionId);

		assertThat(result.get("created").asInt()).isZero();
		assertThat(result.get("revised").asInt()).isEqualTo(1);
		assertThat(result.get("removed").asInt()).isZero();
		JsonNode after = api().get("/api/transactions/{id}", transactionId).ok();
		JsonNode fact = list(after.get("entries")).getFirst();
		assertThat(fact.get("id").asLong()).isEqualTo(factId);
		assertThat(fact.get("status").asString()).isEqualTo("POSTED");
		assertThat(fact.get("amount").decimalValue()).isEqualByComparingTo("-20.10");
		assertThat(fact.get("postedOn").asString()).isEqualTo("2026-10-09");
		assertThat(after.get("date").asString()).as("a data da operação fica a do pendente").isEqualTo("2026-10-08");
		assertThat(after.get("pending").asBoolean()).isFalse();
		assertThat(after.get("source").asString()).isEqualTo("MANUAL");
		assertThat(list(after.get("entries")).stream().filter(e -> e.get("role").asString().equals("COUNTER")))
			.singleElement()
			.satisfies(counter -> {
				assertThat(counter.get("accountId").asLong()).isEqualTo(lanches);
				assertThat(counter.get("amount").decimalValue()).as("a contrapartida acompanha").isEqualByComparingTo("20.10");
			});
		List<JsonNode> records = list(api().get("/api/entries/{id}/source-records", factId).ok());
		assertThat(records).extracting(r -> r.get("externalId").asString())
			.containsExactly("7e000000-0000-4000-8000-000000000011", "7e000000-0000-4000-8000-000000000012");

		// a revisão de fato fica no histórico da transação, num lote de fonte
		JsonNode last = api().get("/api/transactions/{id}/history", transactionId).ok().get(0);
		assertThat(last.get("cause").asString()).isEqualTo("SYNC");
	}
}
