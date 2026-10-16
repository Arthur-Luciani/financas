package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Revisar com "lembrar" (ADR-0002): as pendentes do mesmo favorecido saem da fila juntas; desfazer
 * volta tudo, inclusive o cadastro.
 */
class ReviewFlowTest extends ClassificationFlowTest {

	@Test
	void rememberingForThePayeeTakesTheOthersAlongAndUndoBringsEverythingBack() {
		long checking = checking("Santander");
		long market = category("Mercado");
		JsonNode first = pix(checking, "-87.40", "2026-08-03", "Primor Supermerca");
		JsonNode second = pix(checking, "-40.10", "2026-08-10", "PRIMOR SUPERMERCA");
		JsonNode third = pix(checking, "-12.00", "2026-08-20", "Primor  Supermerca");
		JsonNode other = pix(checking, "-30.00", "2026-08-21", "Uber do Brasil");
		assertThat(queue("2026-08")).hasSize(4)
			.allSatisfy(item -> assertThat(item.get("remember").asBoolean()).isTrue());

		JsonNode decision = review(first.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", market, "title", "Primor")).ok();

		assertThat(counterAccount(decision.get("transaction"))).isEqualTo(market);
		assertThat(decision.get("transaction").get("source").asString()).isEqualTo("RULE");
		assertThat(decision.get("resolution").get("name").asString()).isEqualTo("Primor");
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong)
			.containsExactly(second.get("id").asLong(), third.get("id").asLong());
		assertThat(queue("2026-08")).singleElement()
			.satisfies(item -> assertThat(item.get("transaction").get("id").asLong()).isEqualTo(other.get("id").asLong()));
		assertThat(resolution(third.get("id").asLong()).get("name").asString()).isEqualTo("Primor");
		long batch = decision.get("batchId").asLong();

		undo(batch).ok();

		assertThat(queue("2026-08")).hasSize(4);
		assertThat(pending(transaction(first.get("id").asLong()))).isTrue();
		assertThat(payees()).noneMatch(p -> !p.get("id").isNull());
		assertThat(resolution(first.get("id").asLong()).get("name").asString()).isEqualTo("Primor Supermerca");
	}

	@Test
	void onlyThisClassifiesJustThisOneAsManual() {
		long checking = checking("Itaú");
		long market = category("Feira");
		JsonNode one = pix(checking, "-20.00", "2026-09-03", "Barraca do Zé");
		JsonNode two = pix(checking, "-25.00", "2026-09-04", "Barraca do Zé");

		JsonNode decision = review(one.get("id").asLong(), Map.of("accountId", market, "title", "Pastel")).ok();

		assertThat(decision.get("transaction").get("source").asString()).isEqualTo("MANUAL");
		assertThat(decision.get("transaction").get("title").asString()).isEqualTo("Pastel");
		assertThat(decision.get("leftTheQueue")).isEmpty();
		assertThat(pending(transaction(two.get("id").asLong()))).isTrue();
	}

	@Test
	void aDecisionNeedsAnAccount() {
		long checking = checking("Nubank");
		JsonNode tx = pix(checking, "-1.00", "2026-09-05", "Banca");

		var refused = review(tx.get("id").asLong(), Map.of("scope", "ONLY_THIS"));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Informe a conta da classificação");
	}
}
