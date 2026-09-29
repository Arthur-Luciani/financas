package dev.financas.presentation.web.statement;

import static dev.financas.presentation.web.ApiTestSupport.pdfWithText;
import static dev.financas.presentation.web.ApiTestSupport.upload;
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
 * Ponta a ponta via HTTP contra um SQLite temporario: gera um PDF com o texto do extrato
 * ficticio, importa, confere que reimportar nao duplica e lista as transacoes do mes.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class StatementApiIntegrationTest {

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void importsOnceAndListsTransactionsOfTheMonth() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		byte[] pdf = pdfWithText(SantanderFixture.AUGUST_2026);

		Map<String, Object> first = upload(client, pdf);
		assertThat(first.get("status")).isEqualTo("IMPORTED");
		assertThat(first.get("period")).isEqualTo("2026-08");
		assertThat(first.get("transactionCount")).isEqualTo(6);
		assertThat(first.get("warnings")).isEqualTo(List.of());

		Map<String, Object> second = upload(client, pdf);
		assertThat(second.get("status")).isEqualTo("ALREADY_IMPORTED");

		List<Map<String, Object>> transactions = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(transactions).hasSize(6);
		assertThat(transactions.get(0).get("counterparty")).isEqualTo("MERCADO EXEMPLO");
		assertThat(transactions.get(0).get("amount")).isEqualTo(-50.0);
		assertThat(transactions.get(0).get("kind")).isEqualTo("DEBIT_CARD");
	}

	@Test
	void spaRoutesAreNeverServedFromStaleCache() {
		RestClient client = ApiTestSupport.client(port);
		for (String route : List.of("/", "/importar", "/mes/2026-08")) {
			var response = client.get().uri(route).retrieve().toBodilessEntity();
			assertThat(response.getHeaders().getCacheControl()).as(route).isEqualTo("no-cache");
		}
		var api = client.get().uri("/api/health").retrieve().toBodilessEntity();
		assertThat(api.getHeaders().getCacheControl()).isNull();
	}
}
