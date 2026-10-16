package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** Os Recorrentes pela API: detectar o que se repete, "não é recorrente" e restaurar (ADR-0007). */
class RecurringFlowTest extends InsightsFlowTest {

	private static List<String> keys(JsonNode items) {
		return list(items).stream().map(item -> item.get("groupKey").asString()).toList();
	}

	@Test
	void detectsWhatRepeatsAndLetsTheUserDismissAndRestoreIt() {
		long santander = checking("Santander");
		long lazer = category("Lazer");
		long mercado = category("Mercado");
		for (String month : List.of("07", "08", "09")) {
			spend(santander, "55.00", "2026-" + month + "-10", "CLUBE DO BAIRRO", lazer);
			spend(santander, "30.00", "2026-" + month + "-12", "PIX MARKETPLACE", mercado);
		}
		record(santander, "-1500.00", "2026-08-05", "IMOBILIARIA", null);
		long aluguel = record(santander, "-1500.00", "2026-09-05", "IMOBILIARIA", null);
		extraordinary(spend(santander, "2000.00", "2026-08-20", "LOJA DE MUSICA", lazer));
		extraordinary(spend(santander, "2000.00", "2026-09-20", "LOJA DE MUSICA", lazer));
		matchingAnchor(santander, "2026-09-30");

		JsonNode recurring = api().get("/api/recurring?period=2026-09").ok();

		assertThat(recurring.get("months")).hasSize(3);
		assertThat(keys(recurring.get("items"))).as("o genérico e o extraordinário ficam de fora")
			.containsExactly("key:IMOBILIARIA", "key:CLUBE DO BAIRRO");
		JsonNode clube = recurring.get("items").get(1);
		assertThat(clube.get("typicalAmount").decimalValue()).isEqualByComparingTo("55.00");
		assertThat(clube.get("confident").asBoolean()).isTrue();
		assertThat(clube.get("paidOn").asString()).isEqualTo("2026-09-10");
		assertThat(clube.get("occurrences")).hasSize(3);
		assertThat(clube.get("categoryId").asLong()).isEqualTo(lazer);
		JsonNode imobiliaria = recurring.get("items").get(0);
		assertThat(imobiliaria.get("confident").asBoolean()).as("dois meses: provável").isFalse();
		assertThat(imobiliaria.get("latestTransactionId").asLong()).isEqualTo(aluguel);
		assertThat(imobiliaria.get("categoryId").isNull()).as("pendente: sem categoria").isTrue();
		assertThat(recurring.get("committed").decimalValue()).isEqualByComparingTo("1555.00");
		assertThat(recurring.get("dailySpent").decimalValue()).isEqualByComparingTo("1585.00");

		api().post(Map.of("groupKey", "key:IMOBILIARIA"), "/api/recurring/dismiss").ok();
		api().post(Map.of("groupKey", "key:IMOBILIARIA"), "/api/recurring/dismiss").ok();

		JsonNode dismissed = api().get("/api/recurring?period=2026-09").ok();
		assertThat(keys(dismissed.get("items"))).containsExactly("key:CLUBE DO BAIRRO");
		assertThat(keys(dismissed.get("dismissed"))).containsExactly("key:IMOBILIARIA");
		assertThat(dismissed.get("committed").decimalValue()).isEqualByComparingTo("55.00");

		api().post(Map.of("groupKey", "key:IMOBILIARIA"), "/api/recurring/restore").ok();
		assertThat(keys(api().get("/api/recurring").ok().get("items"))).hasSize(2);

		assertThat(api().post(Map.of("groupKey", " "), "/api/recurring/dismiss").status()).isEqualTo(400);
	}
}
