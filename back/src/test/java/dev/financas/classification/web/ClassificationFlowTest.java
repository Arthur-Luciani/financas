package dev.financas.classification.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;

/** Os passos dos fluxos da Classificação pela API, como a tela os faria. */
abstract class ClassificationFlowTest extends FlowTest {

	protected long checking(String name) {
		return account(Map.of("name", name, "type", "CHECKING"));
	}

	protected long savings(String name) {
		return account(Map.of("name", name, "type", "SAVINGS"));
	}

	protected long category(String name) {
		return account(Map.of("name", name, "type", "CATEGORY", "klass", "EXPENSE"));
	}

	protected long systemAccount(String code) {
		return list(api().get("/api/accounts").ok()).stream()
			.filter(a -> !a.get("system").isNull() && a.get("system").asString().equals(code))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
	}

	private long account(Map<String, Object> body) {
		return api().post(body, "/api/accounts").ok().get("account").get("id").asLong();
	}

	/** Lança à mão um Pix para uma empresa (a fonte diz o tipo); devolve a transação como ficou depois da alteração. */
	protected JsonNode pix(long accountId, String amount, String date, String name) {
		return record(accountId, amount, date, "PIX", amount.startsWith("-") ? "PIX ENVIADO" : "PIX RECEBIDO",
				Map.of("name", name, "personType", "COMPANY"));
	}

	/** Um Pix para uma pessoa (a fonte diz o tipo). */
	protected JsonNode pixToPerson(long accountId, String amount, String date, String name) {
		return record(accountId, amount, date, "PIX", "PIX ENVIADO", Map.of("name", name, "personType", "INDIVIDUAL"));
	}

	protected JsonNode record(long accountId, String amount, String date, String channel, String description,
			Map<String, Object> counterparty) {
		Map<String, Object> body = new HashMap<>();
		body.put("accountId", accountId);
		body.put("amount", amount);
		body.put("postedOn", date);
		body.put("channel", channel);
		body.put("description", description);
		body.put("counterparty", counterparty);
		return api().post(body, "/api/transactions").ok().get("transaction");
	}

	protected JsonNode transaction(long id) {
		return api().get("/api/transactions/{id}", id).ok();
	}

	protected JsonNode resolution(long id) {
		return api().get("/api/transactions/{id}/resolution", id).ok();
	}

	protected Response review(long id, Map<String, Object> decision) {
		return api().post(decision, "/api/review/{id}", id);
	}

	protected List<JsonNode> queue(String month) {
		return list(api().get("/api/review?month={month}", month).ok().get("pending"));
	}

	/** As revisadas do mês (ADR-0033, item 4). */
	protected List<JsonNode> reviewed(String month) {
		return list(api().get("/api/review?month={month}", month).ok().get("reviewed"));
	}

	protected Response correct(long id, Map<String, Object> correction) {
		return api().post(correction, "/api/transactions/{id}/correction", id);
	}

	protected JsonNode previewCorrection(long id, Map<String, Object> correction) {
		return api().post(correction, "/api/transactions/{id}/correction/preview", id).ok();
	}

	protected Response createRule(Map<String, Object> rule) {
		return api().post(rule, "/api/rules");
	}

	protected List<JsonNode> rules() {
		return list(api().get("/api/rules?limit=200").ok());
	}

	/**
	 * A conta do favorecido é a regra dele (ADR-0036): troca as regras só do favorecido por uma, sem direção, que
	 * dá a conta; nula só as tira.
	 */
	protected void payeeRule(long payeeId, Long accountId) {
		for (JsonNode entry : rules()) {
			JsonNode rule = entry.get("rule");
			if (rule.path("payeeId").asLong(-1) == payeeId && rule.path("title").isNull()) {
				api().delete("/api/rules/{id}", rule.get("id").asLong()).ok();
			}
		}
		if (accountId != null) {
			createRule(Map.of("payeeId", payeeId, "counterAccountId", accountId)).ok();
		}
	}

	/** Os favorecidos que têm uma regra para a conta. */
	protected List<JsonNode> payeesWithRuleTo(long accountId) {
		List<Long> ids = rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> rule.path("counterAccountId").asLong(-1) == accountId && !rule.path("payeeId").isNull())
			.map(rule -> rule.get("payeeId").asLong())
			.toList();
		return payees().stream().filter(p -> !p.get("id").isNull() && ids.contains(p.get("id").asLong())).toList();
	}

	protected List<JsonNode> payees() {
		return list(api().get("/api/payees?limit=200").ok());
	}

	protected Response undo(long changeSetId) {
		return api().post(null, "/api/history/{id}/undo", changeSetId);
	}

	protected static boolean pending(JsonNode transaction) {
		return transaction.get("pending").asBoolean();
	}

	/** A conta da contrapartida única; nula se pendente ou sem contrapartida. */
	protected static Long counterAccount(JsonNode transaction) {
		List<JsonNode> counters = list(transaction.get("entries")).stream()
			.filter(entry -> entry.get("role").asString().equals("COUNTER"))
			.toList();
		return counters.size() == 1 && !pending(transaction) ? counters.getFirst().get("accountId").asLong() : null;
	}

	protected static List<String> natures(JsonNode transaction) {
		return list(transaction.get("natures")).stream().map(n -> n.get("nature").asString()).toList();
	}

	protected static List<JsonNode> list(JsonNode array) {
		return StreamSupport.stream((array.has("items") ? array.get("items") : array).spliterator(), false).toList();
	}
}
