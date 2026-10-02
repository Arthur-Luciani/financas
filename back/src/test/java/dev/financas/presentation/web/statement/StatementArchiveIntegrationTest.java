package dev.financas.presentation.web.statement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * O extrato original fica guardado (ADR-0010): o arquivo vai para o banco no import, cada
 * transacao tem o texto das suas linhas, e reenviar o PDF de um mes importado antes de
 * guardar completa o que faltava, sem duplicar nada.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class StatementArchiveIntegrationTest {

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void keepsTheOriginalAndCompletesOldMonthsWhenThePdfIsSentAgain() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		byte[] pdf = ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026);

		Map<String, Object> imported = ApiTestSupport.upload(client, pdf);
		assertThat(imported.get("status")).isEqualTo("IMPORTED");
		assertThat(imported.get("archived")).isEqualTo(true);
		assertThat(storedSize()).isEqualTo(pdf.length);
		assertThat(rawTextOf(client, "MERCADO EXEMPLO")).startsWith("03/08 DEBITO VISA ELECTRON BRASIL");

		// reenviar o mesmo PDF: ja guardado, nada muda
		assertThat(ApiTestSupport.upload(client, pdf).get("archived")).isEqualTo(false);

		// um mes importado antes desta versao: sem arquivo e sem texto original
		jdbc.sql("DELETE FROM statement_file").update();
		jdbc.sql("UPDATE bank_transaction SET raw_text = NULL").update();
		assertThat(rawTextOf(client, "MERCADO EXEMPLO")).isNull();

		Map<String, Object> again = ApiTestSupport.upload(client, pdf);
		assertThat(again.get("status")).isEqualTo("ALREADY_IMPORTED");
		assertThat(again.get("archived")).isEqualTo(true);
		assertThat(storedSize()).isEqualTo(pdf.length);
		assertThat(rawTextOf(client, "MERCADO EXEMPLO")).startsWith("03/08 DEBITO VISA ELECTRON BRASIL");
		assertThat(transactions(client)).hasSize(6);
	}

	private Integer storedSize() {
		return jdbc.sql("SELECT size FROM statement_file").query(Integer.class).optional().orElse(null);
	}

	private static String rawTextOf(RestClient client, String counterparty) {
		return (String) transactions(client).stream()
			.filter(t -> counterparty.equals(t.get("counterparty")))
			.findFirst()
			.orElseThrow()
			.get("rawText");
	}

	private static List<Map<String, Object>> transactions(RestClient client) {
		return client.get().uri("/api/transactions?period=2026-08").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}
}
