package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * As Tendências sobre o Livro, pela API: o mesmo mês dá os mesmos números no Mês e nas Tendências, e o
 * mês sem cobertura (uma âncora que não bate em julho) fica nulo e fora das médias, como o parcial.
 */
class TrendsFlowTest extends InsightsFlowTest {

	@Test
	void theSameMonthGivesTheSameNumbersAndAMonthWithoutCoverageStaysOutOfTheAverages() {
		long santander = checking("Santander");
		long mercado = category("Mercado");
		long lazer = category("Lazer");
		long salario = incomeCategory("Salário");
		spend(santander, "100.00", "2026-06-01", "ZAFFARI", mercado);
		spend(santander, "50.00", "2026-06-10", "CINEMA", lazer);
		record(santander, "1000.00", "2026-06-05", "EMPRESA", salario);
		spend(santander, "400.00", "2026-07-05", "ZAFFARI", mercado);
		spend(santander, "100.00", "2026-08-05", "ZAFFARI", mercado);
		record(santander, "-20.00", "2026-08-06", "FULANO", null);
		spend(santander, "300.00", "2026-09-05", "ZAFFARI", mercado);
		extraordinary(spend(santander, "2000.00", "2026-09-10", "LOJA DE MUSICA", lazer));
		matchingAnchor(santander, "2026-06-30");
		anchor(santander, "2026-07-31", balance(santander, "2026-07-31").add(BigDecimal.TEN).toPlainString());
		matchingAnchor(santander, "2026-08-31");
		matchingAnchor(santander, "2026-09-30");

		JsonNode trends = api().get("/api/trends?to=2026-09&months=4").ok();

		assertThat(trends.get("to").asString()).isEqualTo("2026-09");
		assertThat(list(trends.get("months"))).extracting(month -> month.get("period").asString(),
				month -> month.get("coverage").asString())
			.containsExactly(tuple("2026-06", "COVERED"),
					tuple("2026-07", "NONE"),
					tuple("2026-08", "PARTIAL"),
					tuple("2026-09", "COVERED"));
		assertThat(trends.get("months").get(1).get("spent").isNull()).isTrue();

		JsonNode mercadoTrend = group(trends.get("categories"), mercado);
		assertThat(mercadoTrend.get("values").get(1).isNull()).as("julho sem cobertura").isTrue();
		assertThat(mercadoTrend.get("total").get("last").decimalValue()).isEqualByComparingTo("300.00");
		assertThat(mercadoTrend.get("total").get("average").decimalValue())
			.as("só junho: julho sem cobertura e agosto parcial ficam fora")
			.isEqualByComparingTo("100.00");
		assertThat(mercadoTrend.get("total").get("baseMonths").asInt()).isEqualTo(1);
		assertThat(mercadoTrend.get("total").get("relevant").asBoolean()).isTrue();
		JsonNode lazerTrend = group(trends.get("categories"), lazer);
		assertThat(lazerTrend.get("dayToDay").get("last").decimalValue()).isEqualByComparingTo("0.00");
		assertThat(lazerTrend.get("total").get("last").decimalValue()).isEqualByComparingTo("2000.00");
		assertThat(list(trends.get("categories")).getLast().get("accountId").isNull()).as("Sem categoria por último")
			.isTrue();

		for (JsonNode trendMonth : list(trends.get("months"))) {
			if (trendMonth.get("coverage").asString().equals("NONE")) {
				continue;
			}
			JsonNode month = month(trendMonth.get("period").asString());
			assertThat(trendMonth.get("spent")).isEqualTo(month.get("spent"));
			assertThat(trendMonth.get("income")).isEqualTo(month.get("income"));
			assertThat(trendMonth.get("left")).isEqualTo(month.get("left"));
			assertThat(trendMonth.get("pendingCount")).isEqualTo(month.get("pendingCount"));
			int index = list(trends.get("months")).indexOf(trendMonth);
			for (JsonNode category : list(trends.get("categories"))) {
				Long id = category.get("accountId").isNull() ? null : category.get("accountId").asLong();
				List<JsonNode> groups = list(month.get("spending")).stream()
					.filter(group -> id == null ? group.get("accountId").isNull()
							: !group.get("accountId").isNull() && group.get("accountId").asLong() == id)
					.toList();
				JsonNode value = category.get("values").get(index);
				if (groups.isEmpty()) {
					assertThat(value.get("total").decimalValue()).isZero();
				}
				else {
					assertThat(value).isEqualTo(groups.getFirst().get("totals"));
				}
			}
		}

		// sem "to", a janela termina no último mês com dado e não começa antes do primeiro
		JsonNode all = api().get("/api/trends?months=12").ok();
		assertThat(all.get("to").asString()).isEqualTo("2026-09");
		assertThat(list(all.get("months"))).extracting(month -> month.get("period").asString())
			.containsExactly("2026-06", "2026-07", "2026-08", "2026-09");
	}

	@Test
	void theWindowGoesFromOneToTwelveMonths() {
		assertThat(api().get("/api/trends?months=13").status()).isEqualTo(400);
		assertThat(api().get("/api/trends?months=0").status()).isEqualTo(400);
	}
}
