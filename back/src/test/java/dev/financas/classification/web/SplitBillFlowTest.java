package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** O racha de uma saída (ADR-0048): a parte do usuário numa categoria e uma conta a receber por devedor. */
class SplitBillFlowTest extends ClassificationFlowTest {

	private JsonNode splitBill(long id, Map<String, Object> body) {
		return api().post(body, "/api/transactions/{id}/split-bill", id).ok();
	}

	private static Map<String, Object> debtor(String name, String amount) {
		return Map.of("name", name, "amount", amount);
	}

	private static Map<String, Object> bill(long category, String mine, Map<String, Object> debtor) {
		return Map.of("categoryId", category, "mine", mine, "debtors", List.of(debtor));
	}

	private long accountNamed(String name) {
		return list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("name").asString().equals(name))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
	}

	private boolean hasAccount(String name) {
		return list(api().get("/api/accounts").ok()).stream().anyMatch(a -> a.get("name").asString().equals(name));
	}

	private String error(long id, Map<String, Object> body) {
		var response = api().post(body, "/api/transactions/{id}/split-bill", id);
		assertThat(response.status()).isEqualTo(400);
		return response.body().get("message").asString();
	}

	@Test
	void splitsTheBillCreatingTheDebtorAccountAndCountsOnlyMyShareInTheMonth() {
		long checking = checking("Santander");
		long food = category("Jantares 1");
		JsonNode pizza = pixToPerson(checking, "-90.00", "2026-03-10", "Pizzaria");
		JsonNode before = api().get("/api/net-worth").ok();

		JsonNode result = splitBill(pizza.get("id").asLong(), bill(food, "30.00", debtor("Ana e Bruno", "60.00")));

		JsonNode tx = result.get("transaction");
		assertThat(tx.get("source").asString()).isEqualTo("MANUAL");
		assertThat(list(tx.get("entries")).stream().filter(e -> e.get("role").asString().equals("COUNTER")).count())
			.isEqualTo(2);
		long mother = accountNamed("A receber");
		long child = accountNamed("Ana e Bruno");
		JsonNode childAccount = list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("id").asLong() == child)
			.findFirst()
			.orElseThrow();
		assertThat(childAccount.get("parentId").asLong()).isEqualTo(mother);
		assertThat(childAccount.get("type").asString()).isEqualTo("RECEIVABLE");
		assertThat(api().get("/api/month/{period}", "2026-03").ok().get("spent").get("total").decimalValue())
			.isEqualByComparingTo("30.00");
		assertThat(api().get("/api/net-worth").ok().get("total").decimalValue())
			.as("a conta a receber fica fora do patrimônio: o racha não o muda")
			.isEqualByComparingTo(before.get("total").decimalValue());
		assertThat(result.get("changeSetId").isNull()).isFalse();
	}

	@Test
	void reusesTheDebtorAccountByNameWithAnyCaseAndById() {
		long checking = checking("Itaú");
		long food = category("Jantares 2");
		splitBill(pixToPerson(checking, "-90.00", "2026-08-10", "Pizzaria").get("id").asLong(),
				bill(food, "30.00", debtor("Ana e Bruno", "60.00")));
		long child = accountNamed("Ana e Bruno");

		splitBill(pixToPerson(checking, "-50.00", "2026-08-11", "Sorveteria").get("id").asLong(),
				bill(food, "30.00", debtor("ANA E BRUNO", "20.00")));
		splitBill(pixToPerson(checking, "-40.00", "2026-08-12", "Cinema").get("id").asLong(),
				bill(food, "20.00", Map.of("accountId", child, "amount", "20.00")));

		assertThat(list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("name").asString().equalsIgnoreCase("Ana e Bruno"))
			.count()).as("uma filha só").isEqualTo(1);
		assertThat(list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("name").asString().equals("A receber"))
			.count()).as("uma mãe só").isEqualTo(1);
	}

	@Test
	void createsOneEntryRulePerPayeeAndDoesNotDuplicateIt() {
		long checking = checking("Nubank");
		long food = category("Jantares 3");
		JsonNode anaPix = pixToPerson(checking, "-10.00", "2026-08-01", "Ana Souza");
		long ana = api().post(Map.of("transactionId", anaPix.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();

		for (String day : List.of("10", "11")) {
			JsonNode pizza = pixToPerson(checking, "-90.00", "2026-08-" + day, "Pizzaria");
			Map<String, Object> d = Map.of("name", "Ana e Bruno", "amount", "60.00", "payeeIds", Set.of(ana));
			splitBill(pizza.get("id").asLong(), bill(food, "30.00", d));
		}

		long child = accountNamed("Ana e Bruno");
		List<JsonNode> mine = rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> rule.path("payeeId").asLong(-1) == ana)
			.toList();
		assertThat(mine).singleElement().satisfies(rule -> {
			assertThat(rule.get("direction").asString()).isEqualTo("IN");
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(child);
		});
	}

	@Test
	void undoingTheChangeSetBringsBackTheTransactionAndRemovesWhatItCreated() {
		long checking = checking("Inter");
		long food = category("Jantares 4");
		JsonNode anaPix = pixToPerson(checking, "-10.00", "2026-08-01", "Ana Souza");
		long ana = api().post(Map.of("transactionId", anaPix.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		JsonNode pizza = pixToPerson(checking, "-90.00", "2026-08-10", "Pizzaria");
		int rulesBefore = rules().size();
		boolean motherBefore = hasAccount("A receber");

		long changeSet = splitBill(pizza.get("id").asLong(),
				bill(food, "30.00", Map.of("name", "Só Desfazer", "amount", "60.00", "payeeIds", Set.of(ana))))
			.get("changeSetId").asLong();
		undo(changeSet).ok();

		assertThat(pending(transaction(pizza.get("id").asLong()))).isTrue();
		assertThat(hasAccount("Só Desfazer")).isFalse();
		assertThat(hasAccount("A receber")).isEqualTo(motherBefore);
		assertThat(rules()).hasSize(rulesBefore);
	}

	@Test
	void refusesWhatCannotBeDivided() {
		long checking = checking("Bradesco");
		long food = category("Jantares 5");
		long salary = api().post(Map.of("name", "Salário", "type", "CATEGORY", "klass", "INCOME"), "/api/accounts")
			.ok().get("account").get("id").asLong();
		JsonNode out = pixToPerson(checking, "-90.00", "2026-08-10", "Pizzaria");
		long id = out.get("id").asLong();
		JsonNode in = record(checking, "50.00", "2026-08-10", "PIX", "PIX RECEBIDO", Map.of("name", "Ana"));
		var ana = debtor("Ana", "60.00");

		assertThat(error(in.get("id").asLong(), bill(food, "30.00", ana))).isEqualTo("Só uma saída pode ser dividida com quem te deve");
		assertThat(error(id, bill(salary, "30.00", ana))).isEqualTo("\"Salário\" não é uma categoria de despesa");
		assertThat(error(id, Map.of("categoryId", food, "mine", "90.00", "debtors", List.of()))).isEqualTo("Informe quem deve");
		assertThat(error(id, bill(food, "30.00", Map.of("amount", "60.00")))).isEqualTo("Informe quem deve: o nome ou a conta");
		assertThat(error(id, bill(food, "30.00", debtor("Ana", "59.99"))))
			.isEqualTo("A divisão soma 89.99 e deveria somar 90.00");
		assertThat(error(id, bill(food, "30.00", Map.of("accountId", food, "amount", "60.00"))))
			.isEqualTo("\"Jantares 5\" não é a conta de um devedor");

		splitBill(id, bill(food, "30.00", debtor("Ana", "60.00")));
		long mother = accountNamed("A receber");
		JsonNode other = pixToPerson(checking, "-20.00", "2026-08-11", "Padaria");
		assertThat(error(other.get("id").asLong(), bill(food, "10.00", Map.of("accountId", mother, "amount", "10.00"))))
			.isEqualTo("\"A receber\" não é a conta de um devedor");
		assertThat(transaction(id).get("source").asString()).isEqualTo("MANUAL");
	}

	@Test
	void refusesAJoinedTransactionAndTheOpeningBalance() {
		long checking = checking("Caixa");
		long food = category("Jantares 6");
		pixToPerson(checking, "-70.00", "2026-08-10", "Lanchonete");
		// o estorno se junta sozinho à saída
		record(checking, "70.00", "2026-08-11", "REVERSAL", "PIX DEVOLVIDO", Map.of("name", "Lanchonete"));
		long joined = list(api().get("/api/transactions?from=2026-08-01&to=2026-08-31&accountId=" + checking).ok())
			.stream()
			.filter(tx -> list(tx.get("entries")).stream().filter(e -> e.get("role").asString().equals("FACT")).count() == 2)
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
		assertThat(error(joined, bill(food, "30.00", debtor("Ana", "40.00"))))
			.isEqualTo("Uma transação juntada não se divide em um racha");

		api().post(Map.of("date", "2026-08-31", "balance", "100.00"), "/api/accounts/{id}/anchors", checking).ok();
		long opening = list(api().get("/api/transactions?from=2026-01-01&to=2026-12-31&accountId=" + checking).ok())
			.stream()
			.filter(tx -> list(tx.get("entries")).stream()
				.anyMatch(e -> "OPENING_BALANCE".equals(e.get("accountSystem").asString(null))))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
		var response = api().post(bill(food, "30.00", debtor("Ana", "40.00")), "/api/transactions/{id}/split-bill",
				opening);
		assertThat(response.status()).isEqualTo(409);
		assertThat(response.body().get("message").asString())
			.isEqualTo("O saldo de abertura é calculado pela âncora e não muda à mão");
	}
}
