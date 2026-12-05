package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A lista de Favorecidos pagina no servidor (#558, etapa 7): a busca, o filtro e a página são dele, cada favorecido
 * da página traz as regras dele, e as regras gerais vêm à parte.
 */
class PayeePageFlowTest extends ClassificationFlowTest {

	private JsonNode page(String query) {
		return api().get("/api/payees" + query).ok();
	}

	private List<String> names(JsonNode page) {
		return list(page.get("items")).stream().map(e -> e.get("name").asString()).toList();
	}

	/** O banco é um só para a classe: um cenário só, na ordem. */
	@Test
	void theListPagesSearchesFiltersAndBringsTheRulesOfEachPayee() {
		long checking = checking("Conta Pagina");
		long food = category("Comida Pagina");
		JsonNode first = pixToPerson(checking, "-10.00", "2026-08-04", "Aurora Pagina");
		JsonNode second = pixToPerson(checking, "-20.00", "2026-08-05", "Beltrano Pagina");
		pixToPerson(checking, "-30.00", "2026-08-06", "Cicrano Pagina");
		long aurora = api().post(Map.of("transactionId", first.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().post(Map.of("transactionId", second.get("id").asLong()), "/api/payees").ok();
		payeeRule(aurora, food);
		createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "GERAL PAGINA", "counterAccountId", food)).ok();

		JsonNode all = page("?limit=2");
		assertThat(all.get("total").asInt()).isEqualTo(3);
		assertThat(names(all)).hasSize(2);
		assertThat(names(page("?limit=2&offset=2"))).hasSize(1);
		assertThat(api().get("/api/payees?limit=100000").status()).isEqualTo(400);

		// a busca casa o nome e a conta das regras dele; o filtro e a contagem são do servidor
		assertThat(names(page("?q=beltrano"))).containsExactly("Beltrano Pagina");
		assertThat(names(page("?q=comida pagina"))).containsExactly("Aurora Pagina");
		assertThat(names(page("?filter=WITH_RULE"))).containsExactly("Aurora Pagina");
		assertThat(page("?filter=NO_RULE").get("total").asInt()).isEqualTo(2);
		assertThat(page("?filter=MERGE").get("total").asInt()).isZero();

		// cada favorecido da página traz as regras dele, com o lugar na ordem; as gerais vêm à parte
		JsonNode withRule = list(page("?filter=WITH_RULE").get("items")).getFirst();
		assertThat(list(withRule.get("rules"))).hasSize(1);
		assertThat(withRule.get("rules").get(0).get("rule").get("payeeId").asLong()).isEqualTo(aurora);
		assertThat(page("").get("general").get("total").asInt()).isEqualTo(1);
		assertThat(page("?filter=NO_RULE").get("general").get("total").asInt()).isZero();
		assertThat(page("?q=nada que case").get("general").get("items")).isEmpty();

		// o chip "Juntar?": dois favorecidos com o nome cortado pelo banco se sugerem; o servidor filtra e conta
		JsonNode full = pixToPerson(checking, "-40.00", "2026-08-07", "Rosana Aparecida Dias Lima");
		JsonNode cut = pixToPerson(checking, "-50.00", "2026-08-08", "ROSANA APARECIDA DIAS LIM");
		api().post(Map.of("transactionId", full.get("id").asLong()), "/api/payees").ok();
		api().post(Map.of("transactionId", cut.get("id").asLong()), "/api/payees").ok();
		JsonNode merge = page("?filter=MERGE");
		assertThat(merge.get("total").asInt()).isEqualTo(2);
		assertThat(merge.get("mergeCount").asInt()).isEqualTo(2);
		assertThat(page("").get("mergeCount").asInt()).isEqualTo(2);
		assertThat(page("?filter=NO_RULE").get("mergeCount").asInt()).isEqualTo(2);
		assertThat(list(merge.get("items")).stream().allMatch(e -> !e.get("mergeSuggestions").isEmpty())).isTrue();

		// o favorecido pedido leva à página que o tem
		JsonNode focused = page("?limit=1&focus=" + aurora);
		assertThat(names(focused)).containsExactly("Aurora Pagina");
		assertThat(focused.get("offset").asInt()).isZero();
	}
}
