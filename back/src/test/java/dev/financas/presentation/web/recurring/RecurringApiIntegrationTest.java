package dev.financas.presentation.web.recurring;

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
 * Recorrentes via HTTP com o extrato ficticio de agosto e setembro: o mercado (debito) e o
 * Pix para a pessoa se repetem; salario e o par Pix/estorno nao sao candidatos. Ignorar e
 * restaurar.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class RecurringApiIntegrationTest {

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void detectsWhatRepeatsAndLetsTheUserIgnoreIt() throws IOException {
		RestClient client = ApiTestSupport.client(port);

		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		Map<String, Object> onlyAugust = recurring(client, "");
		assertThat(onlyAugust.get("months")).isEqualTo(List.of("2026-08"));
		assertThat(list(onlyAugust, "items")).isEmpty();

		String september = SantanderFixture.AUGUST_2026.replace("agosto/2026", "setembro/2026")
			.replace("/08", "/09")
			.replace("31/07", "31/08");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(september));

		Map<String, Object> both = recurring(client, "?period=2026-09");
		assertThat(both.get("months")).isEqualTo(List.of("2026-08", "2026-09"));
		List<Map<String, Object>> items = list(both, "items");
		assertThat(items).extracting(i -> i.get("counterpartyKey")).containsExactly("PESSOA EXEMPLO", "MERCADO EXEMPLO");
		assertThat(items.get(0).get("typicalAmount")).isEqualTo(100.0);
		assertThat(items.get(0).get("paidAmount")).isEqualTo(100.0);
		assertThat(items.get(0).get("paidOn")).isEqualTo("2026-09-05");
		assertThat(items.get(0).get("confident")).isEqualTo(false);
		assertThat(both.get("committed")).isEqualTo(150.0);
		assertThat(both.get("dailySpent")).isEqualTo(150.0);

		client.post().uri("/api/recurring/ignore").body(Map.of("counterpartyKey", "PESSOA EXEMPLO")).retrieve()
			.toBodilessEntity();
		Map<String, Object> ignored = recurring(client, "?period=2026-09");
		assertThat(list(ignored, "items")).extracting(i -> i.get("counterpartyKey")).containsExactly("MERCADO EXEMPLO");
		assertThat(list(ignored, "ignored")).extracting(i -> i.get("counterpartyKey")).containsExactly("PESSOA EXEMPLO");
		assertThat(ignored.get("committed")).isEqualTo(50.0);

		client.post().uri("/api/recurring/restore").body(Map.of("counterpartyKey", "PESSOA EXEMPLO")).retrieve()
			.toBodilessEntity();
		assertThat(list(recurring(client, "?period=2026-09"), "items")).hasSize(2);
	}

	private static Map<String, Object> recurring(RestClient client, String query) {
		return client.get().uri("/api/recurring" + query).retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
		return (List<Map<String, Object>>) map.get(key);
	}
}
