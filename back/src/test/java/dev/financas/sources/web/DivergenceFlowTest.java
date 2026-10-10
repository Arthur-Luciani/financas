package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A âncora que não bate aparece como divergência: o saldo que a fonte informa num dia não é o que
 * os lançamentos explicam (faltou ou sobrou lançamento). A abertura continua pela âncora mais antiga.
 */
class DivergenceFlowTest extends SourcesFlowTest {

	@Test
	void anAnchorThatDoesNotMatchIsADivergence() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);

		// no dia seguinte o banco diz um saldo que nenhum lançamento explica
		PLUGGY.balance("5000.00");
		PLUGGY.updatedAt(Instant.parse("2026-10-11T01:30:00Z"));
		JsonNode result = sync(connectionId);

		JsonNode anchor = result.get("anchors").get(0);
		assertThat(anchor.get("date").asString()).isEqualTo("2026-10-09");
		assertThat(anchor.get("matches").asBoolean()).isFalse();
		assertThat(anchor.get("difference").decimalValue()).isEqualByComparingTo("-234.56");

		List<JsonNode> anchors = list(api().get("/api/accounts/{id}/anchors", accountId).ok().get("anchors"));
		assertThat(anchors).extracting(a -> a.get("date").asString(), a -> a.get("matches").asBoolean())
			.containsExactly(org.assertj.core.groups.Tuple.tuple("2026-10-08", true),
					org.assertj.core.groups.Tuple.tuple("2026-10-09", false));
		assertThat(balance(accountId, "2026-10-08")).as("a abertura segue a âncora mais antiga")
			.isEqualByComparingTo("5234.56");
	}
}
