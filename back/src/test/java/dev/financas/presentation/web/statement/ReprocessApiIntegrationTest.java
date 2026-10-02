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
 * Reprocessar extrato (ADR-0010, entrega 4). Para simular uma leitura antiga com erro, o
 * teste mexe direto no banco (uma descricao errada, uma linha que faltou, uma linha a
 * mais); reler o PDF guardado corrige os fatos e mantem as decisoes, e desfazer volta.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class ReprocessApiIntegrationTest {

	private static final long HOBBIES = 6;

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
	void rereadsFixesFactsKeepsDecisionsAndUndoes() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		long statement = ((Number) statements(client).get(0).get("id")).longValue();
		assertThat(statements(client).get(0).get("hasFile")).isEqualTo(true);

		// uma decisao na Pessoa e, como se a leitura antiga tivesse errado, a descricao errada
		long pessoa = id(find(client, "Pessoa Exemplo"));
		client.post()
			.uri("/api/review/" + pessoa)
			.body(Map.of("categoryId", HOBBIES, "extraordinary", false, "scope", "ONLY_THIS", "title", "Presente"))
			.retrieve()
			.toBodilessEntity();
		jdbc.sql("UPDATE bank_transaction SET description = 'PIX ERRADO' WHERE id = :id").param("id", pessoa).update();

		Map<String, Object> preview = preview(client, statement);
		assertThat(preview.get("status")).isEqualTo("OK");
		assertThat(preview.get("unchanged")).isEqualTo(5);
		List<Map<String, Object>> diffs = list(preview, "diffs");
		assertThat(diffs).hasSize(1);
		assertThat(diffs.get(0).get("change")).isEqualTo("CHANGED");
		assertThat(((Map<?, ?>) diffs.get(0).get("before")).get("description")).isEqualTo("PIX ERRADO");
		assertThat(((Map<?, ?>) diffs.get(0).get("after")).get("description")).isEqualTo("PIX ENVIADO");

		// aplicar: o fato e corrigido, a decisao fica
		long reread = batchId(apply(client, statement));
		Map<String, Object> fixed = find(client, "Pessoa Exemplo");
		assertThat(fixed.get("description")).isEqualTo("PIX ENVIADO");
		assertThat(fixed.get("categoryId")).isEqualTo((int) HOBBIES);
		assertThat(fixed.get("title")).isEqualTo("Presente");
		Map<String, Object> batch = recent(client).get(0);
		assertThat(batch.get("cause")).isEqualTo("REPROCESS");
		assertThat(batch.get("summary")).isEqualTo("Releitura de 2026-08: 1 corrigida");
		assertThat(list(preview(client, statement), "diffs")).isEmpty();

		// desfazer volta o fato de antes (e a decisao continua)
		undo(client, reread);
		assertThat(find(client, "Pessoa Exemplo").get("description")).isEqualTo("PIX ERRADO");
		assertThat(find(client, "Pessoa Exemplo").get("title")).isEqualTo("Presente");
		apply(client, statement);

		// uma linha que a leitura antiga perdeu: entra pendente; desfazer tira de novo
		jdbc.sql("DELETE FROM bank_transaction WHERE counterparty = 'MERCADO EXEMPLO'").update();
		List<Map<String, Object>> missing = list(preview(client, statement), "diffs");
		assertThat(missing).extracting(d -> d.get("change")).containsExactly("ADDED");
		long added = batchId(apply(client, statement));
		assertThat(transactions(client)).hasSize(6);
		assertThat(find(client, "MERCADO EXEMPLO").get("categoryId")).isNull();
		undo(client, added);
		assertThat(transactions(client)).hasSize(5);

		// uma linha a mais (lixo da leitura antiga): sai; desfazer volta com o mesmo id
		apply(client, statement);
		jdbc.sql("""
				INSERT INTO bank_transaction (statement_id, line_number, posted_on, kind, description, counterparty,
				    amount, extraordinary, created_at)
				VALUES (:s, 99, '2026-08-20', 'OTHER', 'LIXO', 'LIXO', '-1.00', 0, '2026-08-20T00:00:00Z')""")
			.param("s", statement)
			.update();
		long junk = id(find(client, "LIXO"));
		assertThat(list(preview(client, statement), "diffs")).extracting(d -> d.get("change")).containsExactly("REMOVED");
		long removed = batchId(apply(client, statement));
		assertThat(transactions(client)).hasSize(6);
		undo(client, removed);
		assertThat(id(find(client, "LIXO"))).isEqualTo(junk);

		// mes importado antes de guardar o texto original: completar nao e diferenca
		apply(client, statement);
		jdbc.sql("UPDATE bank_transaction SET raw_text = NULL").update();
		Map<String, Object> onlyRaw = preview(client, statement);
		assertThat(list(onlyRaw, "diffs")).isEmpty();
		assertThat(onlyRaw.get("unchanged")).isEqualTo(6);
		apply(client, statement);
		assertThat((String) find(client, "Pessoa Exemplo").get("rawText")).contains("Pessoa Exemplo");
		assertThat(recent(client).get(0).get("summary")).isEqualTo("Releitura de 2026-08: texto original completado");

		// mes sem o PDF guardado: nao da para reler
		jdbc.sql("DELETE FROM statement_file").update();
		assertThat(preview(client, statement).get("status")).isEqualTo("NO_FILE");
	}

	private static Map<String, Object> preview(RestClient client, long statement) {
		return client.get().uri("/api/statements/" + statement + "/reprocess").retrieve().body(
				new ParameterizedTypeReference<>() {
				});
	}

	private static Map<String, Object> apply(RestClient client, long statement) {
		return client.post().uri("/api/statements/" + statement + "/reprocess").retrieve().body(
				new ParameterizedTypeReference<>() {
				});
	}

	private static void undo(RestClient client, long batchId) {
		client.post().uri("/api/history/" + batchId + "/undo").retrieve().toBodilessEntity();
	}

	private static List<Map<String, Object>> statements(RestClient client) {
		return client.get().uri("/api/statements").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static List<Map<String, Object>> recent(RestClient client) {
		return client.get().uri("/api/history").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static List<Map<String, Object>> transactions(RestClient client) {
		return client.get().uri("/api/transactions?period=2026-08").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static Map<String, Object> find(RestClient client, String counterparty) {
		return transactions(client).stream()
			.filter(t -> counterparty.equals(t.get("counterparty")))
			.findFirst()
			.orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
		return (List<Map<String, Object>>) map.get(key);
	}

	private static long batchId(Map<String, Object> response) {
		return ((Number) response.get("batchId")).longValue();
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
