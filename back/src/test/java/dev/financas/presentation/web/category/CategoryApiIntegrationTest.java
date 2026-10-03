package dev.financas.presentation.web.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Categorias e subcategorias via HTTP: criar, validar nomes/niveis, categorizar numa
 * subcategoria, ver o total da categoria como soma das partes, arquivar e reordenar.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class CategoryApiIntegrationTest {

	private static final long MERCADO = 1;
	private static final long MORADIA = 4;
	private static final long LAZER = 5;

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void subcategoriesSplitTheCategoryTotalWithoutDuplicating() throws IOException {
		RestClient client = ApiTestSupport.client(port);

		long supermercado = idOf(post(client, "/api/categories", Map.of("name", "Supermercado", "parentId", MERCADO)));
		long futebol = idOf(post(client, "/api/categories", Map.of("name", "Futebol", "parentId", LAZER)));

		// nome repetido (sem diferenciar caixa) e subcategoria de subcategoria sao recusados
		assertThatThrownBy(() -> post(client, "/api/categories", Map.of("name", "futebol")))
			.isInstanceOf(HttpClientErrorException.Conflict.class);
		assertThatThrownBy(() -> post(client, "/api/categories", Map.of("name", "Society", "parentId", futebol)))
			.isInstanceOf(HttpClientErrorException.BadRequest.class);

		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		List<Map<String, Object>> pending = client.get()
			.uri("/api/review/pending")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		long mercadoTx = transactionId(pending.get(0));
		long pessoaTx = transactionId(pending.get(1));

		post(client, "/api/review/" + mercadoTx, Map.of("categoryId", supermercado, "extraordinary", false,
				"remember", true));
		post(client, "/api/review/" + pessoaTx, Map.of("categoryId", MERCADO, "extraordinary", false,
				"remember", false));

		Map<String, Object> summary = client.get()
			.uri("/api/transactions/summary?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(summary.get("spent")).isEqualTo(150.0);
		Map<String, Object> mercado = groups(summary).get(0);
		assertThat(mercado.get("name")).isEqualTo("Mercado");
		assertThat(mercado.get("total")).isEqualTo(150.0);
		List<Map<String, Object>> parts = parts(mercado);
		assertThat(parts).extracting(p -> p.get("name")).containsExactly("Geral", "Supermercado");
		assertThat(parts).extracting(p -> p.get("total")).containsExactly(100.0, 50.0);

		// arquivar: some das opcoes (nao aceita novas transacoes), mas o historico continua
		client.patch().uri("/api/categories/" + supermercado).body(Map.of("archived", true)).retrieve().toBodilessEntity();
		assertThat(category(client, supermercado).get("archived")).isEqualTo(true);
		assertThatThrownBy(() -> client.post()
			.uri("/api/transactions/" + pessoaTx + "/correction")
			.body(Map.of("nameScope", "ONLY_THIS", "categoryId", supermercado, "extraordinary", false, "updateRule",
					false))
			.retrieve()
			.toBodilessEntity()).isInstanceOf(HttpClientErrorException.BadRequest.class);

		// "Nao e gasto" e do sistema
		long notSpending = 11;
		assertThatThrownBy(() -> client.patch()
			.uri("/api/categories/" + notSpending)
			.body(Map.of("archived", true))
			.retrieve()
			.toBodilessEntity()).isInstanceOf(HttpClientErrorException.Conflict.class);

		// reordenar: Lazer sobe e troca de lugar com Moradia (atalhos 4 <-> 5)
		post(client, "/api/categories/" + LAZER + "/move", Map.of("direction", "UP"));
		assertThat(category(client, LAZER).get("position")).isEqualTo(4);
		assertThat(category(client, MORADIA).get("position")).isEqualTo(5);

		// renomear
		client.patch().uri("/api/categories/" + futebol).body(Map.of("name", "Futebol society")).retrieve()
			.toBodilessEntity();
		assertThat(category(client, futebol).get("name")).isEqualTo("Futebol society");
	}

	private static Map<String, Object> post(RestClient client, String uri, Map<String, Object> body) {
		return client.post().uri(uri).body(body).retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static Map<String, Object> category(RestClient client, long id) {
		List<Map<String, Object>> all = client.get().uri("/api/categories").retrieve().body(
				new ParameterizedTypeReference<>() {
				});
		return all.stream().filter(c -> ((Number) c.get("id")).longValue() == id).findFirst().orElseThrow();
	}

	private static long idOf(Map<String, Object> category) {
		return ((Number) category.get("id")).longValue();
	}

	@SuppressWarnings("unchecked")
	private static long transactionId(Map<String, Object> pending) {
		return ((Number) ((Map<String, Object>) pending.get("transaction")).get("id")).longValue();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> groups(Map<String, Object> summary) {
		return (List<Map<String, Object>>) summary.get("categories");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> parts(Map<String, Object> group) {
		return (List<Map<String, Object>>) group.get("parts");
	}
}
