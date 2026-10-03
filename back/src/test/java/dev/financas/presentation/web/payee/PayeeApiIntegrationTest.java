package dev.financas.presentation.web.payee;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Favorecido como cadastro (ADR-0008, entrega 2), com o extrato ficticio: "lembrar" na
 * revisao cadastra (o nome vira apelido) e o desfazer apaga; "sou eu" manda a saida para
 * "Nao e gasto"; a categoria padrao, juntar e separar nomes reaplicam o cadastro; o
 * apelido pela gaveta vale para o favorecido todo.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class PayeeApiIntegrationTest {

	private static final long MERCADO = 1;
	private static final long HOBBIES = 6;
	private static final long COMPRAS = 7;
	private static final long NOT_SPENDING = 11;

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void payeeRegistryDrivesNamesAndCategories() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		// revisao com "lembrar" e um nome: cadastra o favorecido, e o nome vira apelido
		Map<String, Object> decision = review(client, id(find(client, "Pessoa Exemplo")), HOBBIES, true, "Futebol");
		assertThat(decision.get("remembered")).isEqualTo(true);
		Map<String, Object> pessoa = find(client, "Pessoa Exemplo");
		assertThat(pessoa.get("name")).isEqualTo("Futebol");
		assertThat(pessoa.get("nameSource")).isEqualTo("NICKNAME");
		assertThat(pessoa.get("title")).isNull();
		assertThat(entry(client, "PESSOA EXEMPLO").get("defaultCategoryId")).isEqualTo((int) HOBBIES);

		// desfazer apaga o cadastro criado pela decisao
		client.post().uri("/api/history/" + decision.get("batchId") + "/undo").retrieve().toBodilessEntity();
		assertThat(entry(client, "PESSOA EXEMPLO").get("id")).isNull();
		pessoa = find(client, "Pessoa Exemplo");
		assertThat(pessoa.get("name")).isEqualTo("Pessoa Exemplo");
		assertThat(pessoa.get("categoryId")).isNull();

		// "sou eu": a saida vai sozinha para "Nao e gasto"; desmarcar devolve para a revisao
		long payee = create(client, "Pessoa Exemplo");
		assertThat(update(client, payee, "Eu", null, true)).isEqualTo(1);
		pessoa = find(client, "Pessoa Exemplo");
		assertThat(pessoa.get("categoryId")).isEqualTo((int) NOT_SPENDING);
		assertThat(pessoa.get("categorySource")).isEqualTo("RULE");
		assertThat(pessoa.get("name")).isEqualTo("Eu");
		assertThat(update(client, payee, "Eu", null, false)).isEqualTo(1);
		assertThat(find(client, "Pessoa Exemplo").get("categoryId")).isNull();

		// categoria padrao, juntar e separar reaplicam o cadastro
		assertThat(update(client, payee, null, COMPRAS, false)).isEqualTo(1);
		assertThat(post(client, "/api/payees/" + payee + "/merge", Map.of("key", "MERCADO EXEMPLO"))).isEqualTo(1);
		assertThat(find(client, "MERCADO EXEMPLO").get("categoryId")).isEqualTo((int) COMPRAS);
		assertThat(find(client, "MERCADO EXEMPLO").get("payeeId")).isEqualTo((int) payee);
		Map<String, Integer> split = client.delete()
			.uri("/api/payees/" + payee + "/aliases/MERCADO EXEMPLO")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(split.get("changed")).isEqualTo(1);
		assertThat(find(client, "MERCADO EXEMPLO").get("categoryId")).isNull();

		// a categoria escolhida a mao (MANUAL) nao muda com o cadastro
		review(client, id(find(client, "MERCADO EXEMPLO")), MERCADO, false, null);
		post(client, "/api/payees/" + payee + "/merge", Map.of("key", "MERCADO EXEMPLO"));
		assertThat(find(client, "MERCADO EXEMPLO").get("categoryId")).isEqualTo((int) MERCADO);

		// apelido pela gaveta ("sempre para"): vale para o favorecido e tira o nome proprio
		long salary = id(find(client, "FULANO DE TAL"));
		rename(client, salary, "Trampo", "ONLY_THIS");
		Map<String, Object> renamed = rename(client, salary, "Salário", "PAYEE");
		assertThat(renamed.get("name")).isEqualTo("Salário");
		assertThat(renamed.get("nameSource")).isEqualTo("NICKNAME");
		assertThat(renamed.get("title")).isNull();
		assertThat(entry(client, "FULANO DE TAL").get("nickname")).isEqualTo("Salário");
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

	private static int update(RestClient client, long payee, String nickname, Long categoryId, boolean self) {
		Map<String, Object> body = new HashMap<>();
		body.put("nickname", nickname);
		body.put("defaultCategoryId", categoryId);
		body.put("self", self);
		Map<String, Integer> result = client.put()
			.uri("/api/payees/" + payee)
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return result.get("changed");
	}

	private static int post(RestClient client, String uri, Map<String, Object> body) {
		Map<String, Integer> result = client.post().uri(uri).body(body).retrieve().body(new ParameterizedTypeReference<>() {
		});
		return result.get("changed");
	}

	/** Da nome pela correcao da sidebar (so o nome) e devolve a transacao como fica. */
	private static Map<String, Object> rename(RestClient client, long id, String name, String scope) {
		client.post()
			.uri("/api/transactions/" + id + "/correction")
			.body(Map.of("name", name, "nameScope", scope, "extraordinary", false, "updateRule", false))
			.retrieve()
			.toBodilessEntity();
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream().filter(t -> ((Number) t.get("id")).longValue() == id).findFirst().orElseThrow();
	}

	private static Map<String, Object> review(RestClient client, long id, long categoryId, boolean remember,
			String title) {
		Map<String, Object> body = new HashMap<>(
				Map.of("categoryId", categoryId, "extraordinary", false, "remember", remember));
		if (title != null) {
			body.put("title", title);
		}
		return client.post().uri("/api/review/" + id).body(body).retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	/** A transacao de agosto com este favorecido (pelo nome ou pela chave). */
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

	/** A linha da tela Favorecidos que tem esta chave. */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> entry(RestClient client, String key) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/payees")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(e -> ((List<Map<String, Object>>) e.get("aliases")).stream().anyMatch(a -> key.equals(a.get("key"))))
			.findFirst()
			.orElseThrow();
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
