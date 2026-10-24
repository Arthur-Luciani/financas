package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A marca de revisão e o mês em dois blocos (ADR-0033, item 4): a fila do mês traz as revisadas com o
 * como ("só esta", "sempre para", "saiu junto com a de …"), e desfazer a decisão as devolve à fila.
 */
class ReviewMarkFlowTest extends ClassificationFlowTest {

	@Test
	void theMonthBringsTheReviewedWithHowAndUndoTakesThemBackToTheQueue() {
		long checking = checking("Santander");
		long market = category("Mercado");
		long transport = category("Transporte");
		long first = id(pix(checking, "-87.40", "2026-08-03", "Primor Supermerca"));
		long second = id(pix(checking, "-40.10", "2026-08-10", "PRIMOR SUPERMERCA"));
		long july = id(pix(checking, "-12.00", "2026-07-20", "Primor Supermerca"));
		long uber = id(pix(checking, "-30.00", "2026-08-21", "Uber do Brasil"));
		long book = id(pix(checking, "-55.00", "2026-08-25", "Livraria Leitura"));
		assertThat(reviewed("2026-08")).isEmpty();

		JsonNode always = review(first, Map.of("scope", "PAYEE", "accountId", market, "title", "Compra do mês")).ok();
		review(uber, Map.of("scope", "ONLY_THIS", "accountId", transport)).ok();

		assertThat(always.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second, july);
		List<JsonNode> august = reviewed("2026-08");
		assertThat(august).extracting(item -> id(item.get("transaction"))).containsExactly(first, second, uber);
		JsonNode chosen = august.get(0);
		assertThat(chosen.get("how").asString()).isEqualTo("PAYEE");
		assertThat(chosen.get("name").asString()).isEqualTo("Compra do mês");
		assertThat(chosen.get("payeeName").asString()).isEqualTo("Primor Supermerca");
		assertThat(chosen.get("along").isNull()).isTrue();
		assertThat(counterAccount(chosen.get("transaction"))).isEqualTo(market);
		JsonNode along = august.get(1);
		assertThat(along.get("how").asString()).isEqualTo("ALONG");
		assertThat(along.get("along").get("id").asLong()).isEqualTo(first);
		assertThat(along.get("along").get("name").asString()).isEqualTo("Compra do mês");
		assertThat(along.get("along").get("date").asString()).isEqualTo("2026-08-03");
		assertThat(august.get(2).get("how").asString()).isEqualTo("ONLY_THIS");
		// a que saiu junto em outro mês aparece no mês dela
		assertThat(reviewed("2026-07")).singleElement().satisfies(item -> {
			assertThat(id(item.get("transaction"))).isEqualTo(july);
			assertThat(item.get("how").asString()).isEqualTo("ALONG");
			assertThat(item.get("along").get("id").asLong()).isEqualTo(first);
		});
		// a pendente fica só em "A revisar"
		assertThat(queue("2026-08")).extracting(item -> id(item.get("transaction"))).containsExactly(book);

		undo(always.get("batchId").asLong()).ok();

		assertThat(reviewed("2026-08")).extracting(item -> id(item.get("transaction"))).containsExactly(uber);
		assertThat(reviewed("2026-07")).isEmpty();
		assertThat(queue("2026-08")).extracting(item -> id(item.get("transaction")))
			.containsExactlyInAnyOrder(first, second, book);
	}

	@Test
	void classifyingOutsideTheReviewDoesNotMarkIt() {
		long checking = checking("Inter");
		long books = category("Livros");
		long book = id(pix(checking, "-55.00", "2026-06-25", "Livraria Leitura"));
		long other = id(pix(checking, "-35.00", "2026-06-26", "Livraria Leitura"));

		correct(book, Map.of("scope", "PAYEE", "accountId", books)).ok();

		assertThat(queue("2026-06")).isEmpty();
		assertThat(pending(transaction(other))).isFalse();
		assertThat(reviewed("2026-06")).isEmpty();
	}

	@Test
	void alwaysForThePayeeOutOfRoutineIsStillAlwaysAndTheOthersLeaveAlong() {
		long checking = checking("Itaú");
		long gifts = category("Presentes");
		long chosen = id(pix(checking, "-80.00", "2026-05-03", "Loja Encanto"));
		long other = id(pix(checking, "-20.00", "2026-05-20", "Loja Encanto"));

		review(chosen, Map.of("scope", "PAYEE", "accountId", gifts, "extraordinary", true)).ok();

		List<JsonNode> may = reviewed("2026-05");
		assertThat(may).extracting(item -> item.get("how").asString()).containsExactly("PAYEE", "ALONG");
		assertThat(may.get(1).get("along").get("id").asLong()).isEqualTo(chosen);
		assertThat(id(may.get(1).get("transaction"))).isEqualTo(other);
	}

	@Test
	void theOneThatComesBackToTheQueueLosesTheMarkAndDecidingAgainMarksTheOnesThatLeaveNow() {
		long checking = checking("Nubank");
		long pets = category("Pets");
		long first = id(pix(checking, "-50.00", "2026-03-03", "Aurora"));
		long second = id(pix(checking, "-20.00", "2026-03-04", "AuroraVilanova"));
		long aurora = api().post(Map.of("transactionId", first), "/api/payees").ok().get("payee").get("id").asLong();
		api().post(Map.of("name", "AuroraVilanova"), "/api/payees/{id}/merge", aurora).ok();
		review(second, Map.of("scope", "PAYEE", "accountId", pets)).ok();
		assertThat(reviewed("2026-03")).extracting(item -> id(item.get("transaction"))).containsExactly(first, second);

		// separar o nome devolve a dela à fila: ela perde a marca
		api().post(Map.of("kind", "NAME", "value", "AURORAVILANOVA"), "/api/payees/{id}/separate", aurora).ok();
		assertThat(queue("2026-03")).extracting(item -> id(item.get("transaction"))).containsExactly(second);
		assertThat(reviewed("2026-03")).extracting(item -> id(item.get("transaction"))).containsExactly(first);

		long third = id(pix(checking, "-30.00", "2026-03-10", "AuroraVilanova"));
		JsonNode again = review(second, Map.of("scope", "PAYEE", "accountId", pets)).ok();

		assertThat(again.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(third);
		List<JsonNode> march = reviewed("2026-03");
		assertThat(march).extracting(item -> id(item.get("transaction"))).containsExactly(first, second, third);
		assertThat(march.get(2).get("along").get("id").asLong()).isEqualTo(second);
	}

	private static long id(JsonNode transaction) {
		return transaction.get("id").asLong();
	}
}
