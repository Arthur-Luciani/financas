package dev.financas.insights.web;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.FlowTest;

/**
 * Base dos fluxos das leituras: um Livro montado pela API, como a tela (e a sincronização) fariam, e o
 * relógio parado em 10/10/2026, porque a cobertura do mês corrente depende de "ontem".
 */
@Import(InsightsFlowTest.FixedClock.class)
public abstract class InsightsFlowTest extends FlowTest {

	public static final Instant NOW = Instant.parse("2026-10-10T15:00:00Z");

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(NOW, ZoneId.of("America/Sao_Paulo"));
		}
	}

	protected long account(String name, String type) {
		return api().post(Map.of("name", name, "type", type), "/api/accounts").ok().get("account").get("id").asLong();
	}

	protected long checking(String name) {
		return account(name, "CHECKING");
	}

	protected long category(String name) {
		return api().post(Map.of("name", name, "type", "CATEGORY", "klass", "EXPENSE"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
	}

	protected long incomeCategory(String name) {
		return api().post(Map.of("name", name, "type", "CATEGORY", "klass", "INCOME"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
	}

	protected long subcategory(long parentId, String name) {
		return api().post(Map.of("name", name, "parentId", parentId), "/api/accounts").ok().get("account").get("id")
			.asLong();
	}

	/**
	 * Lança um fato (no sinal do livro: negativo é saída) de quem informou; com {@code counterAccountId},
	 * já classificado. Devolve o id da transação.
	 */
	protected long record(long accountId, String amount, String date, String counterparty, Long counterAccountId) {
		Map<String, Object> body = new HashMap<>();
		body.put("accountId", accountId);
		body.put("amount", amount);
		body.put("postedOn", date);
		body.put("description", "PIX " + counterparty);
		body.put("counterparty", Map.of("name", counterparty));
		if (counterAccountId != null) {
			body.put("counterAccountId", counterAccountId);
		}
		return api().post(body, "/api/transactions").ok().get("transaction").get("id").asLong();
	}

	/** Gasto de {@code amount} (positivo) na categoria. */
	protected long spend(long accountId, String amount, String date, String counterparty, long categoryId) {
		return record(accountId, new BigDecimal(amount).negate().toPlainString(), date, counterparty, categoryId);
	}

	protected void extraordinary(long transactionId) {
		api().patch(Map.of("extraordinary", true), "/api/transactions/{id}", transactionId).ok();
	}

	protected void join(long transactionId, long otherId) {
		api().post(Map.of("otherId", otherId), "/api/transactions/{id}/join", transactionId).ok();
	}

	/** O saldo efetivado da conta no fim do dia, no sinal do livro. */
	protected BigDecimal balance(long accountId, String date) {
		return api().get("/api/accounts/{id}/balance?date={date}", accountId, date).ok().get("balance").decimalValue();
	}

	/** Âncora de saldo (no sinal do livro). */
	protected JsonNode anchor(long accountId, String date, String balance) {
		return api().post(Map.of("date", date, "balance", balance), "/api/accounts/{id}/anchors", accountId).ok();
	}

	/** Âncora que bate com o saldo calculado no dia. */
	protected void matchingAnchor(long accountId, String date) {
		anchor(accountId, date, balance(accountId, date).toPlainString());
	}

	protected JsonNode month(String period) {
		return api().get("/api/month/{period}", period).ok();
	}

	/** O valor com duas casas, em texto (o número do JSON chega sem os zeros à direita). */
	protected static String money(JsonNode value) {
		return value.decimalValue().setScale(2).toPlainString();
	}

	protected static List<JsonNode> list(JsonNode array) {
		return StreamSupport.stream(array.spliterator(), false).toList();
	}

	/** O grupo de topo com a categoria (nula = "Sem categoria"). */
	protected static JsonNode group(JsonNode groups, Long accountId) {
		return list(groups).stream()
			.filter(group -> accountId == null ? group.get("accountId").isNull()
					: !group.get("accountId").isNull() && group.get("accountId").asLong() == accountId)
			.findFirst()
			.orElseThrow(() -> new AssertionError("sem o grupo " + accountId));
	}
}
