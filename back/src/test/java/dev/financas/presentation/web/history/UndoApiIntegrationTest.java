package dev.financas.presentation.web.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Desfazer lotes (ADR-0010, entrega 3): a correcao da gaveta e um lote so; desfazer com
 * algo mudado depois e conflito, que aponta o lote posterior; na ordem certa volta tudo;
 * desfazer o desfazer refaz; juntar favorecidos se desfaz com o favorecido apagado voltando
 * com o mesmo id e a mesma categoria padrao.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class UndoApiIntegrationTest {

	private static final long HOBBIES = 6;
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
	void undoesInOrderRedoesAndRestoresMergedPayees() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		long pessoa = id(find(client, "Pessoa Exemplo"));

		// revisao (so esta) e depois uma correcao na gaveta com nome e categoria: um lote so
		long review = batchId(client.post()
			.uri("/api/review/" + pessoa)
			.body(Map.of("categoryId", HOBBIES, "extraordinary", false, "scope", "ONLY_THIS"))
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			}));
		int batchesBefore = recent(client).size();
		Map<String, Object> correction = new HashMap<>();
		correction.put("name", "Presente");
		correction.put("nameScope", "ONLY_THIS");
		correction.put("categoryId", COMPRAS);
		correction.put("extraordinary", false);
		correction.put("updateRule", false);
		long drawer = batchId(client.post()
			.uri("/api/transactions/" + pessoa + "/correction")
			.body(correction)
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			}));
		assertThat(recent(client)).hasSize(batchesBefore + 1);
		assertThat(recent(client).get(0).get("summary")).isEqualTo("Correção: Presente → Compras");

		// desfazer a revisao agora e conflito: a correcao mexeu depois
		ResponseEntity<Map<String, Object>> conflict = undo(client, review);
		assertThat(conflict.getStatusCode().value()).isEqualTo(409);
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> conflicts = (List<Map<String, Object>>) conflict.getBody().get("conflicts");
		assertThat(conflicts).hasSize(1);
		assertThat(conflicts.get(0).get("id")).isEqualTo((int) drawer);

		// na ordem: desfaz a correcao, depois a revisao
		assertThat(undo(client, drawer).getStatusCode().value()).isEqualTo(200);
		Map<String, Object> afterDrawerUndo = find(client, "Pessoa Exemplo");
		assertThat(afterDrawerUndo.get("categoryId")).isEqualTo((int) HOBBIES);
		assertThat(afterDrawerUndo.get("title")).isNull();
		ResponseEntity<Map<String, Object>> undoReview = undo(client, review);
		assertThat(undoReview.getStatusCode().value()).isEqualTo(200);
		assertThat(find(client, "Pessoa Exemplo").get("categoryId")).isNull();

		// desfazer o desfazer e refazer; desfazer duas vezes o mesmo lote nao pode
		long undoOfReview = batchId(undoReview.getBody());
		assertThat(undo(client, undoOfReview).getStatusCode().value()).isEqualTo(200);
		assertThat(find(client, "Pessoa Exemplo").get("categoryId")).isEqualTo((int) HOBBIES);
		assertThat((String) recent(client).get(0).get("summary")).startsWith("Refazer: Revisão: Pessoa Exemplo");
		assertThat(undo(client, review).getStatusCode().value()).isEqualTo(409);

		// juntar dois favorecidos e desfazer: o apagado volta com o mesmo id e a categoria
		long a = create(client, "Pessoa Exemplo");
		long b = create(client, "MERCADO EXEMPLO");
		Map<String, Object> mercadoDefault = new HashMap<>();
		mercadoDefault.put("nickname", "Mercadinho");
		mercadoDefault.put("defaultCategoryId", COMPRAS);
		mercadoDefault.put("self", false);
		client.put().uri("/api/payees/" + b).body(mercadoDefault).retrieve().toBodilessEntity();
		assertThat(find(client, "MERCADO EXEMPLO").get("categoryId")).isEqualTo((int) COMPRAS);

		long merge = batchId(client.post()
			.uri("/api/payees/" + a + "/merge")
			.body(Map.of("key", "MERCADO EXEMPLO"))
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			}));
		assertThat(find(client, "MERCADO EXEMPLO").get("payeeId")).isEqualTo((int) a);

		assertThat(undo(client, merge).getStatusCode().value()).isEqualTo(200);
		Map<String, Object> mercado = find(client, "MERCADO EXEMPLO");
		assertThat(mercado.get("payeeId")).isEqualTo((int) b);
		assertThat(mercado.get("name")).isEqualTo("Mercadinho");
		assertThat(mercado.get("categoryId")).isEqualTo((int) COMPRAS);
		assertThat(find(client, "Pessoa Exemplo").get("payeeId")).isEqualTo((int) a);
	}

	private static ResponseEntity<Map<String, Object>> undo(RestClient client, long batchId) {
		return client.post()
			.uri("/api/history/" + batchId + "/undo")
			.exchange((req, res) -> ResponseEntity.status(res.getStatusCode())
				.body(res.bodyTo(new ParameterizedTypeReference<Map<String, Object>>() {
				})));
	}

	private static long create(RestClient client, String key) {
		Map<String, Object> created = client.post()
			.uri("/api/payees")
			.body(Map.of("key", key))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return ((Number) created.get("id")).longValue();
	}

	private static List<Map<String, Object>> recent(RestClient client) {
		return client.get().uri("/api/history").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static Map<String, Object> find(RestClient client, String counterparty) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(t -> counterparty.equals(t.get("counterparty")) || counterparty.equals(t.get("counterpartyKey")))
			.findFirst()
			.orElseThrow();
	}

	private static long batchId(Map<String, Object> response) {
		return ((Number) response.get("batchId")).longValue();
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
