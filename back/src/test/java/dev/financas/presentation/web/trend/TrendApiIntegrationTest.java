package dev.financas.presentation.web.trend;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Tendencias (ADR-0013): a janela comeca no primeiro extrato, o mes sem extrato fica nulo,
 * cada mes tem os mesmos numeros do Mes, com e sem extraordinarios, e os favorecidos somam
 * a janela.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class TrendApiIntegrationTest {

	private static final long COMPRAS = 7;

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void windowStartsAtTheFirstStatementAndLeavesGapsOut() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		String may = SantanderFixture.AUGUST_2026.replace("agosto/2026", "maio/2026")
			.replace("31/07", "30/04")
			.replace("/08", "/05");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(may));
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		// o mercado em Compras nos dois meses; em agosto, extraordinario
		review(client, mercado(client, "2026-05"), false);
		review(client, mercado(client, "2026-08"), true);

		Map<String, Object> trends = trends(client, "?months=6");
		assertThat(trends.get("to")).isEqualTo("2026-08");
		List<Map<String, Object>> months = list(trends, "months");
		assertThat(months).extracting(m -> m.get("period")).containsExactly("2026-05", "2026-06", "2026-07", "2026-08");
		assertThat(months).extracting(m -> m.get("imported")).containsExactly(true, false, false, true);
		// a Pessoa Exemplo continua sem categoria
		assertThat(months.get(3).get("pendingCount")).isEqualTo(1);
		assertThat(((Number) months.get(3).get("income")).doubleValue()).isEqualTo(2000.1);
		assertThat(amount(months.get(3).get("spent"))).containsExactly(150.0, 100.0);

		List<Map<String, Object>> categories = list(trends, "categories");
		Map<String, Object> compras = categories.stream()
			.filter(c -> Integer.valueOf((int) COMPRAS).equals(c.get("categoryId")))
			.findFirst()
			.orElseThrow();
		List<?> values = (List<?>) compras.get("values");
		assertThat(amount(values.get(0))).containsExactly(50.0, 50.0);
		assertThat(values.get(1)).isNull();
		assertThat(values.get(2)).isNull();
		assertThat(amount(values.get(3))).containsExactly(50.0, 0.0);

		List<Map<String, Object>> payees = list(compras, "payees");
		assertThat(payees).hasSize(1);
		assertThat(payees.get(0).get("name")).isEqualTo("MERCADO EXEMPLO");
		assertThat(amount(payees.get(0).get("total"))).containsExactly(100.0, 50.0);
		assertThat(payees.get(0).get("months")).isEqualTo(2);

		// "Sem categoria" por ultimo
		assertThat(categories.getLast().get("categoryId")).isNull();
		assertThat(categories.getLast().get("name")).isEqualTo("Sem categoria");

		// a janela anda com o "to" e encolhe para os meses pedidos
		assertThat(list(trends(client, "?to=2026-07&months=2"), "months")).extracting(m -> m.get("period"))
			.containsExactly("2026-06", "2026-07");
		int tooMany = client.get()
			.uri("/api/trends?months=13")
			.exchange((req, res) -> res.getStatusCode().value());
		assertThat(tooMany).isEqualTo(400);
	}

	private static Map<String, Object> trends(RestClient client, String query) {
		return client.get().uri("/api/trends" + query).retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static long mercado(RestClient client, String period) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=" + period)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(t -> "MERCADO EXEMPLO".equals(t.get("counterparty")))
			.map(t -> ((Number) t.get("id")).longValue())
			.findFirst()
			.orElseThrow();
	}

	private static void review(RestClient client, long id, boolean extraordinary) {
		client.post()
			.uri("/api/review/" + id)
			.body(Map.of("categoryId", COMPRAS, "extraordinary", extraordinary, "remember", false))
			.retrieve()
			.toBodilessEntity();
	}

	/** {total, daily} como numeros. */
	private static List<Double> amount(Object value) {
		Map<?, ?> m = (Map<?, ?>) value;
		return List.of(((Number) m.get("total")).doubleValue(), ((Number) m.get("daily")).doubleValue());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
		return (List<Map<String, Object>>) map.get(key);
	}
}
