package dev.financas.presentation.web.review;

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
import dev.financas.presentation.web.WebApplication;
import dev.financas.presentation.web.ApiTestSupport;

/**
 * Fluxo completo da categorizacao via HTTP, com o extrato ficticio:
 * importar -> automaticas (salario, rendimento, estorno pareado) -> revisar com e sem
 * "lembrar" -> desfazer -> corrigir a regra -> a regra vale no mes seguinte.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class CategorizationApiIntegrationTest {

	private static final long MERCADO = 1;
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
	void reviewLearnsAndMonthSummaryFollows() throws IOException {
		RestClient client = ApiTestSupport.client(port);

		Map<String, Object> imported = ApiTestSupport.upload(client,
				ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));
		// salario, rendimento e o par Pix enviado/devolvido sao automaticos
		assertThat(imported.get("pendingCount")).isEqualTo(2);

		List<Map<String, Object>> pending = get(client, "/api/review/pending", new ParameterizedTypeReference<>() {
		});
		assertThat(pending).hasSize(2);
		Map<String, Object> mercado = pending.get(0);
		Map<String, Object> pessoa = pending.get(1);
		assertThat(mercado.get("counterpartyKey")).isEqualTo("MERCADO EXEMPLO");
		assertThat(mercado.get("rememberByDefault")).isEqualTo(true);
		assertThat(pessoa.get("counterpartyKey")).isEqualTo("PESSOA EXEMPLO");
		assertThat(pessoa.get("rememberByDefault")).isEqualTo(false);

		Map<String, Object> learned = categorize(client, idOf(mercado), MERCADO, false, true);
		assertThat(learned.get("remembered")).isEqualTo(true);

		Map<String, Object> once = categorize(client, idOf(pessoa), HOBBIES, true, false);
		assertThat(once.get("remembered")).isEqualTo(false);

		Map<String, Object> summary = summary(client, "2026-08");
		assertThat(summary.get("pendingCount")).isEqualTo(0);
		assertThat(summary.get("spent")).isEqualTo(150.0);
		assertThat(summary.get("spentWithoutExtraordinary")).isEqualTo(50.0);
		assertThat(summary.get("income")).isEqualTo(2000.1);
		assertThat(names(summary)).containsExactly("Hobbies/Música", "Mercado");

		// desfazer a ultima decisao: a pessoa volta para a fila
		client.post().uri("/api/history/" + once.get("batchId") + "/undo").retrieve().toBodilessEntity();
		assertThat(summary(client, "2026-08").get("pendingCount")).isEqualTo(1);
		assertThat(names(summary(client, "2026-08"))).containsExactly("Sem categoria", "Mercado");

		// corrigir a regra: MERCADO EXEMPLO passa a ser Compras
		client.post()
			.uri("/api/transactions/" + idOf(mercado) + "/correction")
			.body(Map.of("nameScope", "ONLY_THIS", "categoryId", COMPRAS, "extraordinary", false, "updateRule", true))
			.retrieve()
			.toBodilessEntity();
		assertThat(names(summary(client, "2026-08"))).containsExactly("Sem categoria", "Compras");

		// no mes seguinte, a regra ja categoriza MERCADO EXEMPLO sozinho; a pessoa nao tem regra
		String september = SantanderFixture.AUGUST_2026.replace("agosto/2026", "setembro/2026")
			.replace("/08", "/09")
			.replace("31/07", "31/08");
		Map<String, Object> next = ApiTestSupport.upload(client,
				ApiTestSupport.pdfWithText(september));
		assertThat(next.get("status")).isEqualTo("IMPORTED");
		assertThat(next.get("pendingCount")).isEqualTo(1);
		assertThat(names(summary(client, "2026-09"))).containsExactly("Sem categoria", "Compras");

		// a previa de mudar o padrao de MERCADO EXEMPLO de novo alcanca agosto e setembro
		Map<String, Object> preview = client.post()
			.uri("/api/transactions/" + idOf(mercado) + "/rule/preview")
			.body(Map.of("categoryId", MERCADO))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat((List<?>) preview.get("changes")).hasSize(2);
	}

	private static Map<String, Object> categorize(RestClient client, long id, long categoryId, boolean extraordinary,
			boolean remember) {
		return client.post()
			.uri("/api/review/" + id)
			.body(Map.of("categoryId", categoryId, "extraordinary", extraordinary, "remember", remember))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
	}

	private static Map<String, Object> summary(RestClient client, String period) {
		return get(client, "/api/transactions/summary?period=" + period, new ParameterizedTypeReference<>() {
		});
	}

	@SuppressWarnings("unchecked")
	private static List<String> names(Map<String, Object> summary) {
		return ((List<Map<String, Object>>) summary.get("categories")).stream()
			.map(g -> (String) g.get("name"))
			.toList();
	}

	@SuppressWarnings("unchecked")
	private static long idOf(Map<String, Object> pending) {
		return ((Number) ((Map<String, Object>) pending.get("transaction")).get("id")).longValue();
	}

	private static <T> T get(RestClient client, String uri, ParameterizedTypeReference<T> type) {
		return client.get().uri(uri).retrieve().body(type);
	}
}
