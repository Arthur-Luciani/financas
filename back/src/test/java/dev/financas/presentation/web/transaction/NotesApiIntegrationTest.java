package dev.financas.presentation.web.transaction;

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
 * Anotacoes rapidas via HTTP: associa pelo valor (e data), pede escolha quando ha mais de
 * uma candidata, lista o que nao casou ou nao foi entendido, e colar de novo nao duplica.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class NotesApiIntegrationTest {

	/** Extrato ficticio com tres transacoes de R$ 50,00 (o mercado e dois Pix), saldos ok. */
	private static final String THREE_FIFTIES = SantanderFixture.AUGUST_2026.replace(
			"05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
			"05/08 PIX ENVIADO Pessoa Exemplo - 50,00-\nPIX ENVIADO Outra Pessoa - 50,00-\n");

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void attachesByValueAsksWhenAmbiguousAndIsIdempotent() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		Map<String, Object> imported = ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(THREE_FIFTIES));
		assertThat(imported.get("status")).isEqualTo("IMPORTED");

		String notes = """
				03/08 50 mercado da semana
				50 racha pizza
				30 presente devolvido
				0,10 rendimento
				999 nada disso
				nao sei o valor
				""";
		Map<String, Object> result = attach(client, notes);

		assertThat(texts(result, "attached")).containsExactly("mercado da semana", "presente devolvido", "rendimento");
		List<Map<String, Object>> ambiguous = list(result, "ambiguous");
		assertThat(ambiguous).hasSize(1);
		assertThat(noteText(ambiguous.get(0))).isEqualTo("racha pizza");
		// o mercado ja ficou com a anotacao datada; sobram os dois Pix de 50
		List<Map<String, Object>> candidates = list(ambiguous.get(0), "candidates");
		assertThat(candidates).extracting(c -> c.get("counterparty")).containsExactly("Pessoa Exemplo", "Outra Pessoa");
		assertThat(texts(result, "unmatched")).containsExactly("nada disso");
		assertThat(result.get("invalidLines")).isEqualTo(List.of("nao sei o valor"));

		// o usuario escolhe a candidata
		long chosen = ((Number) candidates.get(1).get("id")).longValue();
		client.put().uri("/api/transactions/" + chosen + "/note").body(Map.of("note", "racha pizza")).retrieve()
			.toBodilessEntity();

		// colar de novo: nada muda e a escolhida conta como associada
		Map<String, Object> again = attach(client, notes);
		assertThat(texts(again, "attached")).containsExactly("mercado da semana", "racha pizza", "presente devolvido",
				"rendimento");
		assertThat(list(again, "ambiguous")).isEmpty();

		List<Map<String, Object>> august = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(august).filteredOn(t -> t.get("note") != null).hasSize(4);
	}

	private static Map<String, Object> attach(RestClient client, String text) {
		return client.post().uri("/api/notes/2026-08").body(Map.of("text", text)).retrieve().body(
				new ParameterizedTypeReference<>() {
				});
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
		return (List<Map<String, Object>>) map.get(key);
	}

	@SuppressWarnings("unchecked")
	private static String noteText(Map<String, Object> item) {
		return (String) ((Map<String, Object>) item.get("note")).get("text");
	}

	private static List<String> texts(Map<String, Object> result, String key) {
		List<Map<String, Object>> items = list(result, key);
		return items.stream().map(i -> i.containsKey("note") ? noteText(i) : (String) i.get("text")).toList();
	}
}
