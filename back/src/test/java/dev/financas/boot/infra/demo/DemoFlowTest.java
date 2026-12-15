package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.boot.domain.demo.DemoLife.Phase;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/** O que a demonstração mostra depois de semeada, e o "Sincronizar agora" (ADR-0024, item 3). */
class DemoFlowTest extends DemoFlowBase {

	@Autowired
	private TransactionRepository transactions;

	@Autowired
	private Reclassifier reclassifier;

	@Autowired
	private DismissalRepository dismissals;

	@Autowired
	private Clock clock;

	@Test
	@Order(1)
	void sevenMonthsWithSpendingIncomeAndWhatLeftOver() {
		for (String period : CLOSED_MONTHS) {
			JsonNode month = get("/api/month/{period}", period);
			assertThat(month.get("coverage").asString()).as(period).isEqualTo("COVERED");
			assertThat(money(month.get("spent").get("total"))).as(period).isPositive();
			assertThat(money(month.get("income"))).as(period).isGreaterThan(new BigDecimal("8000"));
			assertThat(money(month.get("left"))).as("Sobrou em " + period).isPositive();
		}
		JsonNode current = get("/api/month/{period}", "2026-10");
		assertThat(money(current.get("spent").get("total"))).isPositive();
		assertThat(current.get("pendingCount").asInt()).isBetween(10, 16);

		JsonNode trends = get("/api/trends?months=6");
		assertThat(list(trends.get("months"))).hasSize(6)
			.allSatisfy(month -> assertThat(month.get("coverage").asString()).isEqualTo("COVERED"));
		assertThat(list(trends.get("categories"))).isNotEmpty();
	}

	@Test
	@Order(2)
	void theReviewQueueHasTheCurrentAndThePreviousMonthAndNothingOlder() {
		assertThat(queue("2026-10")).hasSizeBetween(10, 16);
		assertThat(queue("2026-09")).hasSizeBetween(2, 4);
		for (String period : CLOSED_MONTHS.subList(0, 5)) {
			assertThat(queue(period)).as(period).isEmpty();
		}
		assertThat(queue("2026-10")).allSatisfy(item -> assertThat(item.get("name").asString()).isNotBlank());
	}

	@Test
	@Order(2)
	void someOfTheQueueComesWithAGuess() {
		assertThat(queue("2026-10").stream().filter(item -> !item.get("guesses").isEmpty()).count())
			.isGreaterThanOrEqualTo(1);
	}

	@Test
	@Order(3)
	void recurringShowsTheRentTheSubscriptionsAndTheGym() {
		JsonNode recurring = get("/api/recurring?period=2026-09");

		assertThat(list(recurring.get("items")).stream().map(item -> item.get("name").asString()).toList())
			.contains("Aluguel", "Mensalidade da academia", "Tela+ Streaming", "Ritmo Música Digital",
					"Fibra Ligada Telecom");
		assertThat(list(recurring.get("items")))
			.allSatisfy(item -> assertThat(item.get("confident").asBoolean()).isTrue());
		assertThat(money(recurring.get("committed"))).isGreaterThan(new BigDecimal("2000"));
	}

	@Test
	@Order(4)
	void theRefundIsPairedTheReimbursementOffsetsAndTheExtraordinaryOnesLeaveTheDayToDay() {
		JsonNode september = get("/api/month/{period}", "2026-09");
		assertThat(lines(september)).as("o Pix devolvido anula a compra: nenhuma das duas aparece")
			.noneMatch(line -> line.get("name").asString().contains("Eletro"));

		JsonNode august = get("/api/month/{period}", "2026-08");
		assertThat(lines(august)).anySatisfy(line -> {
			assertThat(line.get("note").asString()).isEqualTo("Metade do jantar");
			assertThat(money(line.get("amount"))).as("o reembolso abate o jantar").isEqualByComparingTo("-86.00");
		});

		JsonNode june = get("/api/month/{period}", "2026-06");
		assertThat(money(june.get("spent").get("total")).subtract(money(june.get("spent").get("dayToDay"))))
			.as("a passagem fica fora do dia a dia")
			.isEqualByComparingTo("1480.00");
	}

	@Test
	@Order(5)
	void theCheckingAccountMatchesItsAnchorAndTheOtherTwoAreIgnoredInTheMap() {
		long checking = list(get("/api/accounts")).stream()
			.filter(account -> account.get("name").asString().equals("Banco Aurora"))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();

		JsonNode anchors = get("/api/accounts/{id}/anchors", checking);

		assertThat(list(anchors.get("anchors"))).isNotEmpty()
			.allSatisfy(anchor -> assertThat(anchor.get("matches").asBoolean()).isTrue());
		assertThat(anchors.get("coverage")).hasSize(1);
		assertThat(anchors.get("coverage").get(0).get("from").asString()).isEqualTo("2026-04-01");
		JsonNode connection = get("/api/connections").get(0);
		assertThat(list(connection.get("accounts")).stream().map(link -> link.get("accountId").isNull()).toList())
			.containsExactlyInAnyOrder(false, true, true);
	}

	@Test
	@Order(6)
	void theActivityTellsWhatHappened() {
		List<String> causes = list(get("/api/history").get("changeSets")).stream().map(changeSet -> changeSet.get("cause").asString()).toList();
		assertThat(causes).contains("SYNC", "DEMO", "TRANSACTION");
		assertThat(changeSetOf("DEMO").get("summary").asString()).isEqualTo("Dados da demonstração");
		assertThat(get("/api/rules").get("total").asInt()).isGreaterThanOrEqualTo(5);
		assertThat(get("/api/payees?limit=200").get("total").asInt()).isGreaterThan(20);
	}

	@Test
	@Order(6)
	void theOrdersOfTheFictionalMailboxNameTwoExpensesInOneChangeSetThatCanBeUndone() throws InterruptedException {
		// o trabalhador busca os ~260 gastos da demonstração um a um antes de aplicar os nomes: no CI lento passou de 20 s
		long deadline = System.nanoTime() + java.time.Duration.ofSeconds(90).toNanos();
		List<String> names = List.of();
		while (System.nanoTime() < deadline) {
			names = list(get("/api/transactions?from=2026-01-01&to=2026-12-31")).stream()
				.map(tx -> tx.toString())
				.toList();
			if (names.stream().anyMatch(tx -> tx.contains("Kit de taças de cristal e mais 1"))
					&& names.stream().anyMatch(tx -> tx.contains("Passagem São Paulo – Salvador"))) {
				break;
			}
			Thread.sleep(100);
		}
		assertThat(names).anyMatch(tx -> tx.contains("Kit de taças de cristal e mais 1"));
		assertThat(names).anyMatch(tx -> tx.contains("Passagem São Paulo – Salvador (ida e volta)"));
		assertThat(changeSetOf("ORDERS").get("summary").asString()).startsWith("Pedidos do email");
	}

	@Test
	@Order(6)
	void theAnnotatedOneOfLastMonthStaysUncategorizedAndExtraordinary() {
		theNoteStaysUncategorizedAndExtraordinary("2026-09");
	}

	@Test
	@Order(6)
	void theBakeryMovedByHandHasNoBaseForARuleSoItDoesNotAskForOne() {
		JsonNode bakery = list(get("/api/payees?limit=200")).stream()
			.filter(payee -> payee.get("name").asString().contains("Trigo Bom"))
			.findFirst()
			.orElseThrow();

		assertThat(bakery.get("ruleHint").isNull()).as("2 em Lanches e 1 em Café não são base").isTrue();
	}

	@Test
	@Order(6)
	void theReviewProposesARuleForTheCafeteriaVisitLeftInTheQueue() {
		YearMonth now = YearMonth.from(LocalDate.now(clock));
		JsonNode visit = java.util.stream.Stream.of(now, now.minusMonths(1), now.minusMonths(2))
			.flatMap(month -> get("/api/review?month=" + month).get("pending").valueStream())
			.filter(item -> item.get("transaction").toString().contains("GRAO DOURADO"))
			.findFirst()
			.orElseThrow();

		JsonNode suggestion = list(get("/api/rules/suggestions?transactionId={id}",
				visit.get("transaction").get("id").asLong()))
			.getFirst();

		assertThat(suggestion.get("kind").asString()).isEqualTo("NEEDS_RULE");
		assertThat(suggestion.get("command").get("accountId").isNull()).as("os 3 cafés dão a categoria").isFalse();
		assertThat(suggestion.get("command").get("rule").get("amountMin").decimalValue()).isEqualByComparingTo("8.50");
		assertThat(suggestion.get("command").get("rule").get("amountMax").decimalValue()).isEqualByComparingTo("9.00");
	}

	@Test
	@Order(6)
	void theSuggestionsOfEachTransactionAndTheJoinsAreTheOnesOfTheWholeHistory() {
		// a referência: o domínio sobre o histórico inteiro e todos os descartes, como era antes da #558, etapa 4
		List<Transaction> all = transactions.findAll();
		Classifier classifier = reclassifier.classifierFor(all);
		LocalDate today = LocalDate.now(clock);
		Set<String> dismissedRules = dismissals.findAll(DismissalRepository.Kind.RULE);
		int withSuggestion = 0;
		for (Transaction tx : all) {
			List<String> expected = RuleSuggestions.forTransaction(tx, all, classifier, dismissedRules, today)
				.stream()
				.map(s -> s.kind() + " " + s.signature())
				.toList();
			List<String> found = list(get("/api/rules/suggestions?transactionId={id}", tx.id())).stream()
				.map(s -> s.get("kind").asString() + " " + s.get("signature").asString())
				.toList();
			assertThat(found).as("as sugestões da transação %d", tx.id()).isEqualTo(expected);
			withSuggestion += found.isEmpty() ? 0 : 1;
		}
		assertThat(withSuggestion).as("a demonstração tem sugestões de regra").isPositive();

		List<String> joins = JoinSuggestions
			.find(all, classifier, dismissals.findAll(DismissalRepository.Kind.JOIN))
			.stream()
			.map(JoinSuggestions.JoinSuggestion::signature)
			.toList();
		assertThat(list(get("/api/join-suggestions")).stream().map(j -> j.get("signature").asString()).toList())
			.isEqualTo(joins);
	}

	@Test
	@Order(6)
	void theSearchOfTheOnesStillPendingAtTheBankFindsWhatTheMonthCounts() {
		String october = "/api/transactions/search?from=2026-10-01&to=2026-10-31";
		JsonNode month = get("/api/month/{period}", "2026-10");
		List<Long> provisionalLines = lines(month).stream()
			.filter(line -> line.get("provisional").asBoolean())
			.map(line -> line.get("transactionId").asLong())
			.distinct()
			.sorted()
			.toList();

		JsonNode found = get(october + "&provisional=true");

		assertThat(found.get("total").asInt()).isEqualTo(month.get("provisionalCount").asInt()).isPositive();
		assertThat(list(found.get("transactions")).stream()
			.map(row -> row.get("transaction").get("id").asLong())
			.sorted()
			.toList()).containsAll(provisionalLines);
		assertThat(get(october + "&provisional=false").get("total").asInt())
			.isEqualTo(get(october).get("total").asInt())
			.isGreaterThan(found.get("total").asInt());
	}

	@Test
	@Order(7)
	void syncNowBringsTodaysAndSettlesThePendingOnesKeepingTheirClassification() {
		JsonNode before = get("/api/month/{period}", "2026-10");
		long yesterdaysPending = lines(before).stream()
			.filter(line -> line.get("provisional").asBoolean() && line.get("date").asString().equals("2026-10-18"))
			.findFirst()
			.orElseThrow()
			.get("transactionId")
			.asLong();
		assertThat(before.get("provisionalCount").asInt()).isEqualTo(3);
		int queueBefore = queue("2026-10").size();

		post("/api/connections/{id}/sync", get("/api/connections").get(0).get("id").asLong());

		JsonNode after = get("/api/month/{period}", "2026-10");
		assertThat(after.get("provisionalCount").asInt()).as("os pendentes foram efetivados").isZero();
		BigDecimal arrivedToday = DemoLife.generate(DemoGateway.SEED, LocalDate.of(2026, 10, 19))
			.facts()
			.stream()
			.filter(fact -> fact.phase() == Phase.NEW)
			.map(fact -> fact.amount().negate())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		assertThat(arrivedToday).isGreaterThanOrEqualTo(new BigDecimal("50.00"));
		assertThat(money(after.get("spent").get("total")).subtract(money(before.get("spent").get("total"))))
			.as("chegaram as compras de hoje")
			.isEqualByComparingTo(arrivedToday);
		assertThat(lines(after)).as("o pendente de ontem continua a mesma transação, já efetivada").anySatisfy(line -> {
			assertThat(line.get("transactionId").asLong()).isEqualTo(yesterdaysPending);
			assertThat(line.get("provisional").asBoolean()).isFalse();
		});
		assertThat(queue("2026-10")).as("o que chegou hoje é de lojas já cadastradas").hasSize(queueBefore);
	}

	@Test
	@Order(8)
	void syncingAgainChangesNothing() {
		JsonNode month = get("/api/month/{period}", "2026-10");
		int changeSets = get("/api/history").get("total").asInt();

		post("/api/connections/{id}/sync", get("/api/connections").get(0).get("id").asLong());

		assertThat(get("/api/month/{period}", "2026-10")).isEqualTo(month);
		assertThat(get("/api/history").get("total").asInt()).as("sem novidade, nenhuma alteração nova").isEqualTo(changeSets);
	}

	@Test
	@Order(9)
	void theHistoryIsPagedAndOldChangeSetsStayReachable() {
		JsonNode first = get("/api/history?limit=2");
		int total = first.get("total").asInt();
		assertThat(total).isGreaterThan(2);
		assertThat(first.get("changeSets")).hasSize(2);
		long newest = first.get("changeSets").get(0).get("id").asLong();

		JsonNode last = get("/api/history?limit=2&offset={offset}&upTo={upTo}", total - 1, newest);
		assertThat(last.get("total").asInt()).isEqualTo(total);
		assertThat(last.get("changeSets")).hasSize(1);
		assertThat(last.get("changeSets").get(0).get("id").asLong()).isLessThan(newest);
	}

	@Test
	@Order(10)
	void theSettingsAppearEmptyAndWritingOrTestingSaysNothingIsSavedNorTested() {
		assertThat(get("/api/connections/settings").get("secretConfigured").asBoolean()).isFalse();
		assertThat(get("/api/orders/settings").get("passwordConfigured").asBoolean()).isFalse();

		for (String[] call : new String[][] { { "PUT", "/api/connections/settings" },
				{ "POST", "/api/connections/settings/test" }, { "PUT", "/api/orders/settings" },
				{ "POST", "/api/orders/settings/test/gmail" }, { "POST", "/api/orders/settings/test/ollama" },
				{ "POST", "/api/orders/settings/test/modelo" }, { "PUT", "/api/orders/ollama/startup" },
				{ "POST", "/api/orders/ollama/start" } }) {
			JsonNode answer = client()
				.method(org.springframework.http.HttpMethod.valueOf(call[0]))
				.uri(call[1])
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.body(java.util.Map.of("user", "a@b.c", "clientId", "x", "onLogin", true))
				.exchange((request, response) -> {
					assertThat(response.getStatusCode().value()).as(call[0] + " " + call[1]).isEqualTo(409);
					return response.bodyTo(JsonNode.class);
				});
			assertThat(answer.get("message").asString()).isEqualTo("Na demonstração nada é gravado nem testado.");
		}
	}
}
