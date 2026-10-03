package dev.financas.presentation.web.transaction;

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
import org.springframework.http.HttpStatusCode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Nome manual da transacao (ADR-0008): a tela recebe o nome e o que o extrato diz, o nome
 * vale em qualquer transacao (inclusive as automaticas), a revisao pode dar nome e o
 * desfazer devolve o nome anterior.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class TitleApiIntegrationTest {

	private static final long HOBBIES = 6;

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void namesTransactionsKeepingTheOriginalAndUndoRestoresIt() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		// sem nome: o que o extrato diz (rendimento nao tem favorecido)
		Map<String, Object> salary = find(client, "FULANO DE TAL");
		assertThat(salary.get("name")).isEqualTo("FULANO DE TAL");
		assertThat(salary.get("nameSource")).isEqualTo("ORIGINAL");
		assertThat(find(client, null).get("name")).isEqualTo("Rendimento da aplicação");

		// o salario e automatico, mas aceita nome
		Map<String, Object> named = setTitle(client, id(salary), "  Salário ");
		assertThat(named.get("name")).isEqualTo("Salário");
		assertThat(named.get("originalName")).isEqualTo("FULANO DE TAL");
		assertThat(named.get("nameSource")).isEqualTo("MANUAL");
		assertThat(find(client, "FULANO DE TAL").get("title")).isEqualTo("Salário");

		// vazio volta ao favorecido; nome longo demais e recusado
		assertThat(setTitle(client, id(salary), "").get("name")).isEqualTo("FULANO DE TAL");
		HttpStatusCode tooLong = client.post()
			.uri("/api/transactions/" + id(salary) + "/correction")
			.body(Map.of("name", "x".repeat(61), "nameScope", "ONLY_THIS", "extraordinary", false, "updateRule", false))
			.exchange((req, res) -> res.getStatusCode());
		assertThat(tooLong.value()).isEqualTo(400);

		// a revisao da nome junto com a categoria; o desfazer devolve o nome de antes
		Map<String, Object> pessoa = find(client, "Pessoa Exemplo");
		setTitle(client, id(pessoa), "Presente");
		Map<String, Object> decision = review(client, id(pessoa), "Churrasco");
		assertThat(find(client, "Pessoa Exemplo").get("name")).isEqualTo("Churrasco");

		client.post().uri("/api/history/" + decision.get("batchId") + "/undo").retrieve().toBodilessEntity();
		Map<String, Object> undone = find(client, "Pessoa Exemplo");
		assertThat(undone.get("title")).isEqualTo("Presente");
		assertThat(undone.get("categoryId")).isNull();

		// sem title na revisao, o nome nao muda
		Map<String, Object> untouched = review(client, id(pessoa), null);
		assertThat(untouched.get("batchId")).isNotNull();
		assertThat(find(client, "Pessoa Exemplo").get("title")).isEqualTo("Presente");
	}

	/** Da nome pela correcao da sidebar (so o nome) e devolve a transacao como fica. */
	private static Map<String, Object> setTitle(RestClient client, long id, String title) {
		client.post()
			.uri("/api/transactions/" + id + "/correction")
			.body(Map.of("name", title, "nameScope", "ONLY_THIS", "extraordinary", false, "updateRule", false))
			.retrieve()
			.toBodilessEntity();
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream().filter(t -> ((Number) t.get("id")).longValue() == id).findFirst().orElseThrow();
	}

	private static Map<String, Object> review(RestClient client, long id, String title) {
		Map<String, Object> body = new HashMap<>(Map.of("categoryId", HOBBIES, "extraordinary", false, "remember", false));
		if (title != null) {
			body.put("title", title);
		}
		return client.post().uri("/api/review/" + id).body(body).retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	/** A transacao de agosto com este favorecido; {@code null} = o rendimento. */
	private static Map<String, Object> find(RestClient client, String counterparty) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(t -> counterparty == null ? "INVESTMENT_YIELD".equals(t.get("kind"))
					: counterparty.equals(t.get("counterparty")))
			.findFirst()
			.orElseThrow();
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
