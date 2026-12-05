package dev.financas.ledger.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;

/** Os passos dos fluxos do Livro pela API, como a tela os faria. */
abstract class LedgerFlowTest extends FlowTest {

	protected long checking(String name) {
		return api().post(Map.of("name", name, "type", "CHECKING"), "/api/accounts").ok().get("account").get("id")
			.asLong();
	}

	protected long savings(String name) {
		return api().post(Map.of("name", name, "type", "SAVINGS"), "/api/accounts").ok().get("account").get("id")
			.asLong();
	}

	protected long category(String name) {
		return api().post(Map.of("name", name, "type", "CATEGORY", "klass", "EXPENSE"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
	}

	protected long subcategory(long parentId, String name) {
		return api().post(Map.of("name", name, "parentId", parentId), "/api/accounts").ok().get("account").get("id")
			.asLong();
	}

	/** Lança à mão, pendente; devolve a resposta inteira (transação e alteração). */
	protected JsonNode record(long accountId, String amount, String postedOn) {
		return api().post(Map.of("accountId", accountId, "amount", amount, "postedOn", postedOn, "description", "PIX"),
				"/api/transactions")
			.ok();
	}

	protected Response classify(long transactionId, long accountId) {
		return api().post(Map.of("accountId", accountId), "/api/transactions/{id}/classify", transactionId);
	}

	protected Response join(long transactionId, long otherId) {
		return api().post(Map.of("otherId", otherId), "/api/transactions/{id}/join", transactionId);
	}

	protected Response separate(long transactionId) {
		return api().post(null, "/api/transactions/{id}/separate", transactionId);
	}

	protected Response undo(long changeSetId) {
		return api().post(null, "/api/history/{id}/undo", changeSetId);
	}

	protected JsonNode transaction(long id) {
		return api().get("/api/transactions/{id}", id).ok();
	}

	protected Response find(long id) {
		return api().get("/api/transactions/{id}", id);
	}

	protected BigDecimal balance(long accountId, String date, String mode) {
		return api().get("/api/accounts/{id}/balance?date={date}&mode={mode}", accountId, date, mode)
			.ok()
			.get("balance")
			.decimalValue();
	}

	protected List<JsonNode> transactions(String from, String to, Long accountId) {
		String uri = "/api/transactions?from=" + from + "&to=" + to + (accountId == null ? "" : "&accountId=" + accountId);
		return list(api().get(uri).ok());
	}

	/** Os ids dos lançamentos da transação, os de fato primeiro. */
	protected static List<Long> entryIds(JsonNode transaction) {
		return list(transaction.get("entries")).stream().map(entry -> entry.get("id").asLong()).toList();
	}

	/** O id da conta de cada contrapartida da transação. */
	protected static List<Long> counterAccounts(JsonNode transaction) {
		return list(transaction.get("entries")).stream()
			.filter(entry -> entry.get("role").asString().equals("COUNTER"))
			.map(entry -> entry.get("accountId").asLong())
			.toList();
	}

	protected static List<JsonNode> list(JsonNode array) {
		// as listas de Favorecidos e Regras vêm em página: os itens (#558, etapa 7)
		return StreamSupport.stream((array.has("items") ? array.get("items") : array).spliterator(), false).toList();
	}
}
