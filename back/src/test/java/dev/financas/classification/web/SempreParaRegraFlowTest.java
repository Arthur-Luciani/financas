package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * "Sempre para" é a regra do favorecido (ADR-0036): cria uma regra "favorecido é X → conta", abaixo das
 * existentes, ou edita a do favorecido que decide a transação; a prévia lista o que a gravação muda; uma
 * conta sua é transferência; a conta do próprio fato é recusada na prévia e na gravação.
 */
class SempreParaRegraFlowTest extends ClassificationFlowTest {

	@Test
	void createsTheRuleBelowTheExistingOnesAndThePreviewMatchesTheDecision() {
		long checking = checking("Santander");
		long market = category("Mercado S1");
		long rides = category("Corridas");
		JsonNode existing = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Uber do Brasil",
				"counterAccountId", rides)).ok().get("rule");
		JsonNode first = pix(checking, "-87.40", "2026-08-03", "Primor Supermerca");
		JsonNode second = pix(checking, "-40.10", "2026-08-10", "PRIMOR SUPERMERCA");
		JsonNode third = pix(checking, "-12.00", "2026-08-20", "Primor  Supermerca");
		pix(checking, "-30.00", "2026-08-21", "Fulano de Tal");
		Map<String, Object> sempre = Map.of("scope", "PAYEE", "accountId", market);

		JsonNode preview = previewCorrection(first.get("id").asLong(), sempre);
		JsonNode decision = review(first.get("id").asLong(), sempre).ok();

		Set<Long> previewed = list(preview.get("changes")).stream()
			.map(change -> change.get("transactionId").asLong())
			.collect(Collectors.toSet());
		Set<Long> decided = list(decision.get("leftTheQueue")).stream().map(JsonNode::asLong).collect(Collectors.toSet());
		decided.add(first.get("id").asLong());
		assertThat(previewed).isEqualTo(decided)
			.containsExactlyInAnyOrder(first.get("id").asLong(), second.get("id").asLong(), third.get("id").asLong());
		JsonNode rule = payeeRules("Primor Supermerca").getFirst();
		assertThat(payeeRules("Primor Supermerca")).hasSize(1);
		assertThat(rule.get("direction").isNull()).isTrue();
		assertThat(rule.get("counterAccountId").asLong()).isEqualTo(market);
		// abaixo das existentes no desempate
		assertThat(rule.get("priority").asInt()).isGreaterThan(existing.get("priority").asInt());
	}

	@Test
	void editsTheRuleOfThePayeeThatDecidesTheTransaction() {
		long checking = checking("Itaú");
		long market = category("Mercado S2");
		long bakery = category("Padaria S2");
		JsonNode first = pix(checking, "-20.00", "2026-08-03", "Casa Bonita");
		review(first.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", market)).ok();
		long ruleId = payeeRules("Casa Bonita").getFirst().get("id").asLong();
		JsonNode next = pix(checking, "-25.00", "2026-08-12", "Casa Bonita");
		assertThat(counterAccount(next)).isEqualTo(market);

		JsonNode preview = previewCorrection(next.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", bakery));
		correct(next.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", bakery)).ok();

		assertThat(list(preview.get("changes")).stream().map(c -> c.get("transactionId").asLong()))
			.contains(next.get("id").asLong());
		assertThat(payeeRules("Casa Bonita")).singleElement().satisfies(rule -> {
			assertThat(rule.get("id").asLong()).isEqualTo(ruleId);
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(bakery);
		});
		assertThat(counterAccount(transaction(next.get("id").asLong()))).isEqualTo(bakery);
		// repetir o mesmo "Sempre para" não muda nada
		long changeSets = api().get("/api/history?limit=1").ok().get("changeSets").get(0).get("id").asLong();
		correct(next.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", bakery)).ok();
		assertThat(payeeRules("Casa Bonita")).hasSize(1);
		assertThat(payeeRules("Casa Bonita").getFirst().get("counterAccountId").asLong()).isEqualTo(bakery);
		assertThat(changeSets).isPositive();
	}

	@Test
	void anAccountOfYoursMakesATransferWithNoMarkOnThePayee() {
		long checking = checking("Nubank");
		long savings = savings("Reserva");
		JsonNode out = pix(checking, "-300.00", "2026-08-03", "Joana Pereira Lima");

		JsonNode decision = review(out.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", savings)).ok();
		JsonNode in = pix(checking, "100.00", "2026-08-09", "Joana Pereira Lima");

		assertThat(natures(decision.get("transaction"))).containsExactly("TRANSFER");
		assertThat(counterAccount(in)).isEqualTo(savings);
		assertThat(natures(in)).containsExactly("TRANSFER");
		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).findFirst().orElseThrow().has("self")).isFalse();
	}

	@Test
	void theAccountOfTheFactItselfIsRefusedInThePreviewAndInTheDecision() {
		long checking = checking("Banco Roxo");
		long savings = savings("Poupança Roxa");
		JsonNode fromChecking = pix(checking, "-60.00", "2026-09-08", "Wanderley");
		pix(savings, "-70.00", "2026-09-09", "Wanderley");
		Map<String, Object> sempre = Map.of("scope", "PAYEE", "accountId", savings);
		String refusal = "uma regra do favorecido para ela seria uma transferência para ela mesma";

		var preview = api().post(sempre, "/api/transactions/{id}/correction/preview", fromChecking.get("id").asLong());
		var decision = review(fromChecking.get("id").asLong(), sempre);

		assertThat(preview.status()).isEqualTo(400);
		assertThat(preview.body().get("message").asString())
			.startsWith("\"Poupança Roxa\" é a conta das transações de ")
			.endsWith(refusal);
		assertThat(decision.status()).isEqualTo(400);
		assertThat(decision.body().get("message").asString())
			.startsWith("\"Poupança Roxa\" é a conta das transações de ")
			.endsWith(refusal);
		assertThat(rules()).noneMatch(r -> r.get("rule").get("counterAccountId").asLong() == savings);
	}

	@Test
	void withTheTwoDirectionRulesOnlyTheOneOfTheDirectionOfTheTransactionChanges() {
		long checking = checking("Inter");
		long savings = savings("Cofrinho");
		long market = category("Mercado S5");
		long payee = api().post(Map.of("name", "Joaquim Alves"), "/api/payees").ok().get("payee").get("id").asLong();
		createRule(Map.of("payeeId", payee, "direction", "OUT", "counterAccountId", savings)).ok();
		createRule(Map.of("payeeId", payee, "direction", "IN", "counterAccountId", savings)).ok();
		JsonNode out = pix(checking, "-90.00", "2026-08-03", "Joaquim Alves");
		assertThat(counterAccount(out)).isEqualTo(savings);

		correct(out.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", market)).ok();

		List<JsonNode> mine = payeeRules(payee);
		assertThat(mine).hasSize(2);
		assertThat(mine).filteredOn(r -> r.get("direction").asString().equals("OUT"))
			.singleElement()
			.satisfies(r -> assertThat(r.get("counterAccountId").asLong()).isEqualTo(market));
		assertThat(mine).filteredOn(r -> r.get("direction").asString().equals("IN"))
			.singleElement()
			.satisfies(r -> assertThat(r.get("counterAccountId").asLong()).isEqualTo(savings));
	}

	@Test
	void thePreviewWithAboveMatchesTheSavingInATieOfPriority() {
		long checking = checking("C6");
		long bakery = category("Padaria S6");
		long other = category("Outros S6");
		long below = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Coisa", "direction", "OUT",
				"counterAccountId", other)).ok().get("rule").get("id").asLong();
		JsonNode bread = pix(checking, "-9.00", "2026-08-08", "Padaria Pão Quente");
		Map<String, Object> rule = new HashMap<>(Map.of("scope", "RULE", "accountId", bakery, "aboveRuleId", below, "rule",
				Map.of("counterpartyOp", "STARTS_WITH", "counterpartyText", "PADARIA")));

		JsonNode preview = previewCorrection(bread.get("id").asLong(), rule);
		JsonNode saved = correct(bread.get("id").asLong(), rule).ok();

		// a regra nova fica acima da outra, que empata com ela em especificidade: a prévia diz o que a gravação faz
		JsonNode change = list(preview.get("changes")).stream()
			.filter(c -> c.get("transactionId").asLong() == bread.get("id").asLong())
			.findFirst()
			.orElseThrow();
		assertThat(change.get("accountAfter").asLong()).isEqualTo(counterAccount(saved.get("transaction")))
			.isEqualTo(bakery);
	}

	/** As regras do favorecido de nome {@code name} (os testes da classe dividem o banco). */
	private List<JsonNode> payeeRules(String name) {
		long id = payees().stream()
			.filter(p -> !p.get("id").isNull() && p.get("name").asString().equalsIgnoreCase(name))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
		return payeeRules(id);
	}

	private List<JsonNode> payeeRules(long payee) {
		return rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> !rule.get("payeeId").isNull() && rule.get("payeeId").asLong() == payee)
			.toList();
	}
}
