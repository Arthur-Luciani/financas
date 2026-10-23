package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
	void aPaymentIntermediaryIsRememberedLikeAnyPayee() {
		long checking = checking("Inter");
		long shopping = category("Compras");
		JsonNode first = pix(checking, "-80.00", "2026-06-04", "PIX Marketplace");
		JsonNode second = pix(checking, "-35.00", "2026-06-12", "PIX MARKETPLACE");
		assertThat(queue("2026-06")).hasSize(2).allSatisfy(item -> assertThat(item.get("remember").asBoolean()).isTrue());

		JsonNode decision = review(first.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", shopping)).ok();

		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second.get("id").asLong());
		assertThat(counterAccount(transaction(second.get("id").asLong()))).isEqualTo(shopping);
		assertThat(payees()).filteredOn(p -> !p.get("id").isNull())
			.singleElement()
			.satisfies(p -> assertThat(p.get("defaultAccountId").asLong()).isEqualTo(shopping));
		assertThat(counterAccount(pix(checking, "-20.00", "2026-06-20", "PIX Marketplace"))).isEqualTo(shopping);
	}

	@Test
	void outOfRoutineWhileRememberingForThePayeeMarksOnlyThisOne() {
		long checking = checking("Bradesco");
		long gifts = category("Presentes");
		JsonNode first = pix(checking, "-350.00", "2026-07-03", "Loja de Brinquedos");
		JsonNode second = pix(checking, "-40.00", "2026-07-10", "Loja de Brinquedos");
		JsonNode third = pix(checking, "-25.00", "2026-07-20", "Loja de Brinquedos");

		JsonNode decision = review(first.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", gifts, "extraordinary", true)).ok();

		JsonNode tx = decision.get("transaction");
		assertThat(counterAccount(tx)).isEqualTo(gifts);
		assertThat(tx.get("source").asString()).isEqualTo("MANUAL");
		assertThat(tx.get("extraordinary").asBoolean()).isTrue();
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong)
			.containsExactly(second.get("id").asLong(), third.get("id").asLong());
		assertThat(List.of(transaction(second.get("id").asLong()), transaction(third.get("id").asLong())))
			.allSatisfy(other -> {
				assertThat(counterAccount(other)).isEqualTo(gifts);
				assertThat(other.get("source").asString()).isEqualTo("RULE");
				assertThat(other.get("extraordinary").asBoolean()).isFalse();
			});
		assertThat(payees()).filteredOn(p -> p.get("defaultAccountId").asLong() == gifts).hasSize(1);
		assertThat(api().get("/api/history?limit=1").ok().get("batches").get(0).get("summary").asString())
			.endsWith("· esta fora da rotina");

		undo(decision.get("batchId").asLong()).ok();

		assertThat(List.of(first, second, third))
			.allSatisfy(t -> assertThat(pending(transaction(t.get("id").asLong()))).isTrue());
		assertThat(transaction(first.get("id").asLong()).get("extraordinary").asBoolean()).isFalse();
		assertThat(payees()).noneMatch(p -> p.get("defaultAccountId").asLong() == gifts);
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
