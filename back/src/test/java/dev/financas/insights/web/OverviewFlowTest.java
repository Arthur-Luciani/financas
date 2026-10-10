package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O "A fazer" pela API: os meses que existem pela cobertura, a revisar por mês, a conta sem dados desde
 * uma data (ou nunca conferida) e a divergência de saldo.
 */
class OverviewFlowTest extends InsightsFlowTest {

	@Test
	void whatNeedsAttention() {
		long santander = checking("Santander");
		long poupanca = account("Poupança", "SAVINGS");
		long nubank = checking("Nubank");
		long itau = checking("Itaú");
		long mercado = category("Mercado");
		record(santander, "-30.00", "2026-08-05", "FULANO", null);
		record(santander, "-12.50", "2026-09-03", "CICLANO", null);
		spend(santander, "20.00", "2026-09-04", "ZAFFARI", mercado);
		matchingAnchor(santander, "2026-10-09");
		record(poupanca, "200.00", "2026-08-10", "EU MESMO", null);
		matchingAnchor(poupanca, "2026-10-01");
		spend(nubank, "5.00", "2026-09-10", "PADARIA", mercado);
		spend(itau, "8.00", "2026-09-11", "PADARIA", mercado);
		anchor(itau, "2026-09-30", "100.00");
		anchor(itau, "2026-10-09", "92.50");

		JsonNode overview = api().get("/api/overview").ok();

		assertThat(list(overview.get("months"))).extracting(month -> month.get("period").asString(),
				month -> month.get("coverage").asString())
			.containsExactly(tuple("2026-08", "PARTIAL"), tuple("2026-09", "COVERED"), tuple("2026-10", "COVERED"));
		assertThat(overview.get("lastMonth").asString()).isEqualTo("2026-10");
		assertThat(list(overview.get("toReview"))).extracting(month -> month.get("period").asString(),
				month -> month.get("count").asInt(), month -> money(month.get("outflow")))
			.containsExactly(tuple("2026-08", 1, "30.00"), tuple("2026-09", 1, "12.50"));
		assertThat(list(overview.get("stale"))).extracting(account -> account.get("accountId").asLong(),
				account -> account.get("since").isNull() ? null : account.get("since").asString())
			.containsExactly(tuple(poupanca, "2026-10-01"), tuple(nubank, null));
		assertThat(list(overview.get("divergences"))).singleElement().satisfies(divergence -> {
			assertThat(divergence.get("accountId").asLong()).isEqualTo(itau);
			assertThat(divergence.get("name").asString()).isEqualTo("Itaú");
			assertThat(divergence.get("difference").decimalValue()).isEqualByComparingTo("-7.50");
		});
	}
}
