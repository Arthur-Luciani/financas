package dev.financas.presentation.web.transaction;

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
 * A resolucao gravada (ADR-0012, item 9): nome, favorecido e regras ficam no banco, e o
 * banco acompanha o import, a regra nova, o apelido e o desfazer.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class ResolutionIntegrationTest {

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
	void theDatabaseKeepsUpWithImportRulesNicknameAndUndo() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		// o import ja grava o nome de todas
		assertThat(jdbc.sql("SELECT count(*) FROM bank_transaction WHERE name IS NULL").query(Long.class).single())
			.isZero();
		assertThat(stored("Pessoa Exemplo")).containsEntry("name", "Pessoa Exemplo")
			.containsEntry("name_source", "ORIGINAL")
			.containsEntry("name_rule_id", null);

		// uma regra que da nome: o banco passa a dizer o nome e a regra
		long pessoa = ((Number) stored("Pessoa Exemplo").get("id")).longValue();
		client.post()
			.uri("/api/transactions/" + pessoa + "/rule")
			.body(Map.of("byPayee", false, "counterpartyOp", "CONTAINS", "counterpartyText", "pessoa exemplo", "title",
					"Presente"))
			.retrieve()
			.toBodilessEntity();
		Map<String, Object> named = stored("Pessoa Exemplo");
		assertThat(named).containsEntry("name", "Presente").containsEntry("name_source", "RULE");
		assertThat(named.get("name_rule_id")).isNotNull();
		long ruleBatch = lastBatchId(client);

		// apelido do favorecido: o nome do favorecido muda, o nome mostrado segue a regra
		client.post().uri("/api/payees").body(Map.of("key", "PESSOA EXEMPLO")).retrieve().toBodilessEntity();
		Number payeeId = (Number) stored("Pessoa Exemplo").get("payee_id");
		assertThat(payeeId).isNotNull();
		client.put()
			.uri("/api/payees/" + payeeId)
			.body(Map.of("nickname", "Fulana", "self", false))
			.retrieve()
			.toBodilessEntity();
		assertThat(stored("Pessoa Exemplo")).containsEntry("payee_name", "Fulana").containsEntry("name", "Presente");

		// desfazer o apelido e depois a regra: o banco volta ao que o extrato diz
		undo(client, lastBatchId(client));
		undo(client, ruleBatch);
		assertThat(stored("Pessoa Exemplo")).containsEntry("name", "Pessoa Exemplo")
			.containsEntry("payee_name", "Pessoa Exemplo")
			.containsEntry("name_source", "ORIGINAL")
			.containsEntry("name_rule_id", null);
	}

	/** As colunas da transacao deste favorecido, como estao no banco. */
	private Map<String, Object> stored(String counterparty) {
		return jdbc.sql("""
				SELECT id, payee_id, payee_name, name, name_source, name_rule_id
				FROM bank_transaction WHERE counterparty = :c""").param("c", counterparty).query().singleRow();
	}

	private static long lastBatchId(RestClient client) {
		List<Map<String, Object>> batches = client.get()
			.uri("/api/history?limit=1")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return ((Number) batches.get(0).get("id")).longValue();
	}

	private static void undo(RestClient client, long batchId) {
		client.post().uri("/api/history/" + batchId + "/undo").retrieve().toBodilessEntity();
	}
}
