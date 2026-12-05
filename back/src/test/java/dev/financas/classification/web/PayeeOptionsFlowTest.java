package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O seletor de favorecido sob demanda (#573): os mais usados, a busca por parte do nome e os escolhidos pelo id, sem a
 * lista inteira.
 */
class PayeeOptionsFlowTest extends ClassificationFlowTest {

	private JsonNode options(String query) {
		return api().get("/api/payees/options" + query).ok();
	}

	private List<String> names(JsonNode options) {
		return list(options.get("items")).stream().map(e -> e.get("name").asString()).toList();
	}

	private long register(JsonNode transaction) {
		return api().post(Map.of("transactionId", transaction.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
	}

	/** O banco é um só para a classe: um cenário só, na ordem. */
	@Test
	void thePickerAsksForTheMostUsedSearchesAndLabelsById() {
		long checking = checking("Conta Seletor");
		long joao = register(pixToPerson(checking, "-10.00", "2026-09-01", "João Seletor"));
		pixToPerson(checking, "-11.00", "2026-09-02", "João Seletor");
		pixToPerson(checking, "-12.00", "2026-09-03", "João Seletor");
		long maria = register(pixToPerson(checking, "-20.00", "2026-09-04", "Maria Seletor"));
		pixToPerson(checking, "-21.00", "2026-09-05", "Maria Seletor");
		long padaria = register(pixToPerson(checking, "-30.00", "2026-09-06", "Padaria Do Centro"));
		api().put(Map.of("nickname", "Pão Quente"), "/api/payees/" + padaria).ok();

		// sem busca: os mais usados, do mais usado ao menos, e quantos o cadastro tem
		JsonNode top = options("?limit=2");
		assertThat(names(top)).containsExactly("João Seletor", "Maria Seletor");
		assertThat(top.get("items").get(0).get("count").asInt()).isEqualTo(3);
		assertThat(top.get("total").asInt()).isEqualTo(3);

		// a busca: parte do nome, sem acento nem caixa; o apelido e o nome do cadastro
		assertThat(names(options("?q=joao"))).containsExactly("João Seletor");
		assertThat(names(options("?q=SELETOR"))).containsExactly("João Seletor", "Maria Seletor");
		assertThat(names(options("?q=pao quente"))).containsExactly("Pão Quente");
		JsonNode byName = list(options("?q=padaria").get("items")).getFirst();
		assertThat(byName.get("name").asString()).isEqualTo("Pão Quente");
		assertThat(byName.get("alias").asString()).isEqualTo("Padaria do Centro");
		assertThat(options("?q=nada que case").get("items")).isEmpty();

		// pelos ids: o rótulo do escolhido, na ordem pedida
		assertThat(names(options("?ids=" + maria + "," + joao))).containsExactly("Maria Seletor", "João Seletor");
		assertThat(options("?ids=" + joao).get("items").get(0).get("alias").isNull()).isTrue();

		assertThat(api().get("/api/payees/options?limit=0").status()).isEqualTo(400);
		assertThat(api().get("/api/payees/options?limit=1000").status()).isEqualTo(400);
	}
}
