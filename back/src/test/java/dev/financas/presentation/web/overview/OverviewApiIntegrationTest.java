package dev.financas.presentation.web.overview;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Visao geral com "hoje" fixo em 15/10/2026: importados junho e agosto, entao julho e um
 * buraco e setembro ja fechou sem extrato. "A revisar" vem um item por mes.
 */
@SpringBootTest(classes = { WebApplication.class, OverviewApiIntegrationTest.FixedClock.class },
		webEnvironment = WebEnvironment.RANDOM_PORT)
class OverviewApiIntegrationTest {

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-10-15T12:00:00Z"), ZoneId.of("America/Sao_Paulo"));
		}
	}

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void listsMonthsGapsAndPendingPerMonth() throws IOException {
		RestClient client = ApiTestSupport.client(port);

		Map<String, Object> empty = overview(client);
		assertThat(empty.get("latest")).isNull();
		assertThat(empty.get("toImport")).isEqualTo(List.of("2026-09"));

		String june = SantanderFixture.AUGUST_2026.replace("agosto/2026", "junho/2026")
			.replace("/08", "/06")
			.replace("31/07", "31/05");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(june));

		Map<String, Object> overview = overview(client);
		assertThat(overview.get("latest")).isEqualTo("2026-08");
		assertThat(overview.get("months")).isEqualTo(List.of(Map.of("period", "2026-06", "imported", true),
				Map.of("period", "2026-07", "imported", false), Map.of("period", "2026-08", "imported", true)));
		assertThat(overview.get("toImport")).isEqualTo(List.of("2026-07", "2026-09"));
		assertThat(overview.get("toReview")).isEqualTo(List.of(
				Map.of("period", "2026-06", "count", 2, "amount", 150.0),
				Map.of("period", "2026-08", "count", 2, "amount", 150.0)));
		assertThat(overview.get("ruleCount")).isEqualTo(0);

		List<Map<String, Object>> junePending = client.get()
			.uri("/api/review/pending?period=2026-06")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(junePending).hasSize(2);

		Map<String, Object> summary = client.get()
			.uri("/api/transactions/summary?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		// entradas 2.000,10 - gasto 150,00 (ainda sem categoria, mas e gasto)
		assertThat(summary.get("balance")).isEqualTo(1850.1);
	}

	private static Map<String, Object> overview(RestClient client) {
		return client.get().uri("/api/overview").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}
}
