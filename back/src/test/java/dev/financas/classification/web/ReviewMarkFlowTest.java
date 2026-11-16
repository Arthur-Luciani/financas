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

		undo(always.get("changeSetId").asLong()).ok();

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
		long savings = savings("Reserva");
		long pets = category("Pets");
		long first = id(pix(checking, "-50.00", "2026-03-03", "Aurora"));
		long partner = id(pix(savings, "50.00", "2026-03-03", "Aurora"));
		review(first, Map.of("scope", "PAYEE", "accountId", pets)).ok();
		assertThat(reviewed("2026-03")).extracting(item -> id(item.get("transaction"))).containsExactly(first);

		// juntar e separar devolve as duas à fila (separar não cria fato, então não reclassifica): ela perde a marca
		api().post(Map.of("otherId", partner), "/api/transactions/{id}/join", first).ok();
		api().post(Map.of(), "/api/transactions/{id}/separate", first).ok();
		// a parte da entrada volta com outro id
		List<Long> inQueue = queue("2026-03").stream().map(item -> id(item.get("transaction"))).toList();
		assertThat(inQueue).hasSize(2).contains(first);
		long other = inQueue.stream().filter(each -> each != first).findFirst().orElseThrow();
		assertThat(reviewed("2026-03")).isEmpty();

		JsonNode again = review(first, Map.of("scope", "PAYEE", "accountId", pets)).ok();

		assertThat(again.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(other);
		List<JsonNode> march = reviewed("2026-03");
		assertThat(march).extracting(item -> id(item.get("transaction"))).containsExactly(first, other);
		assertThat(march.get(1).get("along").get("id").asLong()).isEqualTo(first);
	}

	@Test
	void aRuleCreatedInTheReviewMarksTheChosenAndTheOnesThatLeaveAlongAndUndoTakesThemBack() {
		long checking = checking("Bradesco");
		long sport = category("Esporte");
		long first = id(pix(checking, "-55.00", "2026-04-03", "Quadra Central"));
		long second = id(pix(checking, "-45.00", "2026-04-10", "QUADRA CENTRAL"));
		long third = id(pix(checking, "-35.00", "2026-04-17", "Quadra Central"));
		long other = id(pix(checking, "-25.00", "2026-04-20", "Livraria Leitura"));

		JsonNode decision = review(first, Map.of("scope", "RULE", "accountId", sport, "payeeOfTransaction", true,
				"rule", Map.of("direction", "OUT"))).ok();

		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second, third);
		List<JsonNode> april = reviewed("2026-04");
		assertThat(april).extracting(item -> id(item.get("transaction"))).containsExactly(first, second, third);
		assertThat(april).extracting(item -> item.get("how").asString()).containsExactly("RULE", "ALONG", "ALONG");
		assertThat(april.get(1).get("along").get("id").asLong()).isEqualTo(first);
		assertThat(counterAccount(april.get(0).get("transaction"))).isEqualTo(sport);
		assertThat(queue("2026-04")).extracting(item -> id(item.get("transaction"))).containsExactly(other);

		undo(decision.get("changeSetId").asLong()).ok();

		assertThat(reviewed("2026-04")).isEmpty();
		assertThat(queue("2026-04")).extracting(item -> id(item.get("transaction")))
			.containsExactlyInAnyOrder(first, second, third, other);
	}

	@Test
	void theMonthReadByItsDatesHoldsOnlyTheTransactionsOfThatMonth() {
		long checking = checking("Sicredi");
		long market = category("Feira");
		long transport = category("Ônibus");
		long chosen = id(pix(checking, "-30.00", "2026-02-27", "Feira do Produtor"));
		id(pix(checking, "-31.00", "2026-01-15", "Feira do Produtor"));
		id(pix(checking, "-32.00", "2026-02-03", "FEIRA DO PRODUTOR"));
		id(pix(checking, "-33.00", "2026-03-01", "Feira do Produtor"));
		long bus = id(pix(checking, "-4.50", "2026-03-02", "Viação Azul"));
		id(pix(checking, "-4.60", "2026-02-28", "Viação Azul"));
		id(pix(checking, "-9.90", "2026-02-10", "Banca do Zé"));
		review(chosen, Map.of("scope", "PAYEE", "accountId", market)).ok();
		review(bus, Map.of("scope", "ONLY_THIS", "accountId", transport)).ok();

		for (String month : List.of("2026-01", "2026-02", "2026-03")) {
			JsonNode ofTheMonth = api().get("/api/review?month={month}", month).ok();
			assertThat(list(ofTheMonth.get("pending")))
				.as("a fila de %s", month)
				.allSatisfy(item -> assertThat(item.get("transaction").get("date").asString()).startsWith(month));
			assertThat(list(ofTheMonth.get("reviewed")))
				.as("as revisadas de %s, com a escolhida de outro mês", month)
				.allSatisfy(item -> assertThat(item.get("transaction").get("date").asString()).startsWith(month));
		}
		assertThat(queue("2026-02")).as("a Banca do Zé, de 10/02, segue pendente").isNotEmpty();
		assertThat(reviewed("2026-03")).as("a revisada de 02/03 está no mês dela").isNotEmpty();
		assertThat(reviewed("2026-01")).singleElement()
			.satisfies(item -> assertThat(item.get("along").get("date").asString()).isEqualTo("2026-02-27"));
	}

	private static long id(JsonNode transaction) {
		return transaction.get("id").asLong();
	}
}
