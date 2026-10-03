package dev.financas.presentation.web.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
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

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;
import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Historico de decisoes (ADR-0010, entrega 2): cada acao vira um lote com o antes e o
 * depois, a transacao tem a sua linha do tempo, o banco recusa mexer no historico, e mudar
 * uma decisao fora de um lote e erro.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class HistoryApiIntegrationTest {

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

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private TransactionRepository transactions;

	@Test
	void everyActionBecomesABatchWithBeforeAndAfter() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		// o import categoriza sozinho salario, rendimento e o par estornado: um lote
		Map<String, Object> imported = recent(client).get(0);
		assertThat(imported.get("cause")).isEqualTo("IMPORT");
		assertThat((String) imported.get("summary")).startsWith("Import de 2026-08");
		assertThat(imported.get("transactionCount")).isEqualTo(4);

		// revisao com "lembrar" e nome: a transacao e o favorecido criado
		long pessoa = id(find(client, "Pessoa Exemplo"));
		Map<String, Object> decision = review(client, pessoa, HOBBIES, "PAYEE", "Futebol");
		Map<String, Object> reviewed = recent(client).get(0);
		assertThat(reviewed.get("cause")).isEqualTo("REVIEW");
		assertThat(reviewed.get("summary")).isEqualTo("Revisão: Futebol → Hobbies/Música · lembrar para Futebol");
		assertThat(reviewed.get("transactionCount")).isEqualTo(1);
		assertThat(reviewed.get("payeeCount")).isEqualTo(1);

		// correcao na gaveta e desfazer da revisao tambem viram lotes
		client.post()
			.uri("/api/transactions/" + pessoa + "/correction")
			.body(Map.of("nameScope", "ONLY_THIS", "categoryId", COMPRAS, "extraordinary", false, "updateRule", false))
			.retrieve()
			.toBodilessEntity();
		assertThat(recent(client).get(0).get("summary")).isEqualTo("Correção: Futebol → Compras");

		// a linha do tempo da transacao, do mais novo para o mais velho
		List<Map<String, Object>> timeline = history(client, pessoa);
		assertThat(timeline).extracting(e -> e.get("cause")).containsExactly("DRAWER", "REVIEW");
		Map<String, Object> first = timeline.get(1);
		assertThat(((Map<?, ?>) first.get("before")).get("categoryId")).isNull();
		assertThat(((Map<?, ?>) first.get("after")).get("categoryId")).isEqualTo((int) HOBBIES);
		assertThat(((Map<?, ?>) first.get("after")).get("source")).isEqualTo("MANUAL");

		// mudanca de cadastro na tela Favorecidos
		assertThat(decision.get("remembered")).isEqualTo(true);
		long payee = ((Number) find(client, "Pessoa Exemplo").get("payeeId")).longValue();
		Map<String, Object> self = new HashMap<>();
		self.put("nickname", "Eu");
		self.put("defaultCategoryId", null);
		self.put("self", true);
		client.put().uri("/api/payees/" + payee).body(self).retrieve().toBodilessEntity();
		Map<String, Object> payeeBatch = recent(client).get(0);
		assertThat(payeeBatch.get("cause")).isEqualTo("PAYEE");
		assertThat(payeeBatch.get("summary")).isEqualTo("Favorecido: Futebol");
		assertThat(payeeBatch.get("payeeCount")).isEqualTo(1);

		// salvar sem mudar nada nao cria lote
		int before = recent(client).size();
		client.put().uri("/api/payees/" + payee).body(self).retrieve().toBodilessEntity();
		assertThat(recent(client)).hasSize(before);

		// o banco recusa alterar ou apagar o historico
		assertThatThrownBy(() -> jdbc.sql("UPDATE change_batch SET summary = 'x'").update())
			.hasMessageContaining("so de inclusao");
		assertThatThrownBy(() -> jdbc.sql("DELETE FROM transaction_change").update())
			.hasMessageContaining("so de inclusao");

		// mudar uma decisao fora de um lote e erro: nenhum caminho escapa do historico
		Transaction t = transactions.findById(pessoa).orElseThrow();
		assertThatThrownBy(() -> transactions.save(t.categorize(HOBBIES, CategorySource.MANUAL)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("fora de um lote");
	}

	private static Map<String, Object> review(RestClient client, long id, long categoryId, String scope, String title) {
		return client.post()
			.uri("/api/review/" + id)
			.body(Map.of("categoryId", categoryId, "extraordinary", false, "scope", scope, "title", title))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
	}

	private static List<Map<String, Object>> recent(RestClient client) {
		return client.get().uri("/api/history").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static List<Map<String, Object>> history(RestClient client, long id) {
		return client.get().uri("/api/transactions/" + id + "/history").retrieve().body(new ParameterizedTypeReference<>() {
		});
	}

	private static Map<String, Object> find(RestClient client, String counterparty) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream().filter(t -> counterparty.equals(t.get("counterparty"))).findFirst().orElseThrow();
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
