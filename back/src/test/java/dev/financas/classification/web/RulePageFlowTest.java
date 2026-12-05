package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A lista de Regras pagina no servidor (#558, etapa 7): a ordem é a efetiva (mais condições primeiro, depois a
 * prioridade), cada regra traz o lugar dela, e a busca, os filtros e as contagens são do servidor.
 */
class RulePageFlowTest extends ClassificationFlowTest {

	private long rule(String text, long account, Map<String, Object> more) {
		java.util.Map<String, Object> body = new java.util.HashMap<>(more);
		body.put("counterpartyOp", "CONTAINS");
		body.put("counterpartyText", text);
		body.put("counterAccountId", account);
		return createRule(body).ok().get("rule").get("id").asLong();
	}

	private JsonNode page(String query) {
		return api().get("/api/rules" + query).ok();
	}

	private List<Long> ids(JsonNode page) {
		return list(page.get("items")).stream().map(e -> e.get("rule").get("id").asLong()).toList();
	}

	/** O banco é um só para a classe: um cenário só, na ordem. */
	@Test
	void theListPagesSearchesFiltersAndMovesOnTheServer() {
		long food = category("Comida");
		long pets = category("Bichos");

		// a ordem efetiva: mais condições primeiro, depois a prioridade (a regra nova vale antes entre as iguais)
		long plain = rule("UBER", food, Map.of());
		long specific = rule("IFOOD", food, Map.of("direction", "OUT"));
		long newest = rule("RAPPI", food, Map.of());
		JsonNode all = page("?limit=2");
		assertThat(ids(all)).containsExactly(specific, newest);
		assertThat(all.get("total").asInt()).isEqualTo(3);
		assertThat(list(all.get("items")).stream().map(e -> e.get("position").asInt()).toList()).containsExactly(1, 2);
		assertThat(ids(page("?limit=2&offset=2"))).containsExactly(plain);
		assertThat(list(page("?limit=2&offset=2").get("items")).getFirst().get("position").asInt()).isEqualTo(3);
		assertThat(all.get("counts").get("all").asInt()).isEqualTo(3);
		assertThat(all.get("counts").get("off").asInt()).isZero();
		// nenhuma foi seguida: as três estão sem uso
		assertThat(all.get("counts").get("idle").asInt()).isEqualTo(3);

		// uma página grande demais é recusada, e uma regra vem pelo id
		assertThat(api().get("/api/rules?limit=100000").status()).isEqualTo(400);
		assertThat(api().get("/api/rules/{id}", plain).ok().get("position").asInt()).isEqualTo(3);

		// a busca casa a frase e a conta de destino, sem olhar a caixa; os filtros e as contagens são do servidor
		long vet = rule("VETERINARIA", pets, Map.of());
		api().put(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "UBER", "counterAccountId", food,
				"enabled", false), "/api/rules/{id}", plain).ok();
		assertThat(ids(page("?q=ifood"))).containsExactly(specific);
		assertThat(ids(page("?q=bichos"))).containsExactly(vet);
		assertThat(ids(page("?filter=OFF"))).containsExactly(plain);
		assertThat(page("?filter=OFF").get("total").asInt()).isEqualTo(1);
		assertThat(ids(page("?filter=ON"))).containsExactly(specific, vet, newest);
		// o lugar é o da ordem inteira, não o da página filtrada
		assertThat(list(page("?filter=OFF").get("items")).getFirst().get("position").asInt()).isEqualTo(4);
		assertThat(page("").get("counts").get("off").asInt()).isEqualTo(1);
		assertThat(ids(page("?filter=IDLE"))).containsExactly(specific, vet, newest);
		assertThat(page("").get("counts").get("idle").asInt()).isEqualTo(3);

		// subir e descer trocam com a vizinha do escopo, sem a ordem inteira
		assertThat(ids(page(""))).containsExactly(specific, vet, newest, plain);
		api().put(Map.of("delta", 1, "scope", "ALL"), "/api/rules/{id}/move", vet).ok();
		assertThat(ids(page(""))).containsExactly(specific, newest, vet, plain);
		api().put(Map.of("delta", -1, "scope", "ALL"), "/api/rules/{id}/move", vet).ok();
		assertThat(ids(page(""))).containsExactly(specific, vet, newest, plain);
		// na ponta, nada muda
		api().put(Map.of("delta", -1, "scope", "ALL"), "/api/rules/{id}/move", specific).ok();
		assertThat(ids(page(""))).containsExactly(specific, vet, newest, plain);
	}
}
