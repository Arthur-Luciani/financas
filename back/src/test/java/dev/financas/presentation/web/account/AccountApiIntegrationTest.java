package dev.financas.presentation.web.account;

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
 * A tela Conta com o extrato ficticio de agosto e de outubro (setembro falta): saldo do
 * ultimo extrato, livro mes a mes com o buraco, saldo de cada dia e destaques.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class AccountApiIntegrationTest {

	/** Outubro abre com o saldo final de agosto, mas setembro nao foi importado. */
	private static final String OCTOBER = SantanderFixture.AUGUST_2026.replace("agosto/2026", "outubro/2026")
		.replace("/08", "/10")
		.replace("31/07", "30/09")
		.replace("SALDO EM 30/09 1.000,00", "SALDO EM 30/09 2.850,10")
		.replace("(=) Saldo de Conta Corrente em 30/09 1.000,00", "(=) Saldo de Conta Corrente em 30/09 2.850,10")
		.replace("123456 50,00- 950,00", "123456 50,00- 2.800,10")
		.replace("- 0,10 850,10", "- 0,10 2.700,20")
		.replace("- 2.000,00 2.850,10", "- 2.000,00 4.700,20")
		.replace("- 30,00 2.850,10", "- 30,00 4.700,20")
		.replace("SALDO EM 31/10 2.850,10", "SALDO EM 31/10 4.700,20");

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	@SuppressWarnings("unchecked")
	void accountShowsBalanceLedgerAndDays() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		Map<String, Object> imported = ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(OCTOBER));
		assertThat(imported.get("status")).isEqualTo("IMPORTED");

		List<Map<String, Object>> accounts = client.get()
			.uri("/api/account")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(accounts).hasSize(1);
		Map<String, Object> account = accounts.get(0);
		assertThat(account.get("bank")).isEqualTo("Santander");
		assertThat(account.get("branch")).isEqualTo("1234");
		assertThat(account.get("balanceDate")).isEqualTo("2026-10-31");
		assertThat(((Number) account.get("balance")).doubleValue()).isEqualTo(4700.20);

		List<Map<String, Object>> months = (List<Map<String, Object>>) account.get("months");
		assertThat(months).extracting(m -> m.get("period")).containsExactly("2026-08", "2026-09", "2026-10");
		Map<String, Object> august = months.get(0);
		assertThat(((Number) august.get("opening")).doubleValue()).isEqualTo(1000.00);
		assertThat(((Number) august.get("income")).doubleValue()).isEqualTo(2030.10);
		assertThat(((Number) august.get("outflow")).doubleValue()).isEqualTo(180.00);
		assertThat(((Number) august.get("closing")).doubleValue()).isEqualTo(2850.10);
		assertThat(months.get(1).get("imported")).isEqualTo(false);
		// outubro abre com o fim de agosto, mas setembro falta: nao "continua"
		assertThat(months.get(2).get("continues")).isEqualTo(false);

		List<Map<String, Object>> days = (List<Map<String, Object>>) account.get("days");
		assertThat(days.get(0).get("date")).isEqualTo("2026-07-31");
		assertThat(((Number) days.get(0).get("balance")).doubleValue()).isEqualTo(1000.00);
		Map<String, Object> aug5 = days.stream().filter(d -> "2026-08-05".equals(d.get("date"))).findFirst().orElseThrow();
		assertThat(((Number) aug5.get("balance")).doubleValue()).isEqualTo(850.10);
		assertThat(days).extracting(d -> d.get("date")).contains("2026-08-31", "2026-10-31");

		// destaques: o salario e a devolucao do Pix (entradas), sem os rendimentos
		List<Map<String, Object>> highlights = (List<Map<String, Object>>) account.get("highlights");
		assertThat(highlights).extracting(h -> ((Number) h.get("amount")).doubleValue())
			.containsExactly(2000.00, 30.00, 2000.00, 30.00);
	}
}
