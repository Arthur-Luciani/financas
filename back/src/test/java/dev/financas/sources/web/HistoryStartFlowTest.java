package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;

/**
 * O início do histórico escolhido pelo usuário ({@code since} no {@code pluggy.properties}): a
 * primeira sincronização não traz nada de antes dele — nem o que a fonte manda por causa do fuso —,
 * a conta nasce acompanhada desde ele, o saldo de abertura fica nesse dia e o mês começa coberto.
 */
class HistoryStartFlowTest extends SourcesFlowTest {

	@DynamicPropertySource
	static void historyStart(DynamicPropertyRegistry registry) {
		registry.add("cofre.pluggy.since", () -> "2026-10-01");
	}

	@Test
	void theFirstSyncStartsAtTheChosenDayAndTheMonthIsCovered() {
		long connectionId = connect();

		JsonNode result = sync(connectionId);

		// só o pendente de 08/10; o Pix de 01/10 02h27 em UTC é 30/09 em São Paulo e fica de fora
		assertThat(result.get("created").asInt()).isEqualTo(1);
		assertThat(result.get("anchors").get(0).get("matches").asBoolean()).isTrue();

		long accountId = checkingAccount(connectionId);
		JsonNode account = list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("id").asLong() == accountId)
			.findFirst()
			.orElseThrow();
		assertThat(account.get("openedOn").asString()).isEqualTo("2026-10-01");
		List<JsonNode> openings = transactions(accountId).stream()
			.filter(tx -> counterSystem(tx).equals("OPENING_BALANCE"))
			.toList();
		assertThat(openings).singleElement().satisfies(tx -> assertThat(tx.get("date").asString()).isEqualTo("2026-10-01"));
		assertThat(balance(accountId, "2026-10-08")).isEqualByComparingTo("5234.56");

		JsonNode overview = api().get("/api/overview").ok();
		assertThat(list(overview.get("months"))).extracting(m -> m.get("period").asString(), m -> m.get("coverage").asString())
			.containsExactly(tuple("2026-10", "COVERED"));
	}

	/** O código de sistema da contrapartida ("" se não é de sistema ou se há mais de uma). */
	private static String counterSystem(JsonNode transaction) {
		List<JsonNode> counters = list(transaction.get("entries")).stream()
			.filter(entry -> entry.get("role").asString().equals("COUNTER"))
			.toList();
		return counters.size() == 1 ? counters.getFirst().path("accountSystem").asString("") : "";
	}
}
