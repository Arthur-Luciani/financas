package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;

/** Lançar à mão, classificar, consultar o saldo e desfazer a classificação, pela API. */
class ClassifyFlowTest extends LedgerFlowTest {

	@Test
	void anExpenseRecordedByHandIsPendingUntilClassifiedAndThenTheBalancesAreRight() {
		long santander = checking("Santander");
		long market = category("Mercado");
		category("Lazer");

		JsonNode recorded = record(santander, "-87.40", "2026-08-05");
		JsonNode pending = recorded.get("transaction");
		long id = pending.get("id").asLong();

		assertThat(recorded.get("batchId").isNumber()).isTrue();
		assertThat(pending.get("pending").asBoolean()).isTrue();
		assertThat(pending.get("natures").get(0).get("nature").asString()).isEqualTo("PENDING");
		assertThat(transactions("2026-08-01", "2026-08-31", santander)).extracting(tx -> tx.get("id").asLong())
			.containsExactly(id);

		JsonNode classified = classify(id, market).ok().get("transaction");

		assertThat(classified.get("pending").asBoolean()).isFalse();
		assertThat(classified.get("source").asString()).isEqualTo("MANUAL");
		assertThat(classified.get("natures").get(0).get("nature").asString()).isEqualTo("EXPENSE");
		assertThat(classified.get("natures").get(0).get("amount").decimalValue()).isEqualByComparingTo("87.40");
		assertThat(counterAccounts(classified)).containsExactly(market);
		assertThat(entryIds(classified).getFirst()).isEqualTo(entryIds(pending).getFirst());
		assertThat(balance(santander, "2026-08-04", "POSTED")).isEqualByComparingTo("0");
		assertThat(balance(santander, "2026-08-05", "POSTED")).isEqualByComparingTo("-87.40");
		assertThat(balance(market, "2026-08-31", "POSTED")).isEqualByComparingTo("87.40");
	}

	@Test
	void theBalanceAlsoComesInTheSignOfTheClass() {
		long nubank = checking("Nubank");
		long salary = api().post(java.util.Map.of("name", "Salário", "type", "CATEGORY", "klass", "INCOME"),
				"/api/accounts").ok().get("account").get("id").asLong();
		long id = record(nubank, "4100.00", "2026-08-05").get("transaction").get("id").asLong();
		classify(id, salary).ok();

		JsonNode income = api().get("/api/accounts/{id}/balance?date=2026-08-31", salary).ok();

		assertThat(income.get("balance").decimalValue()).isEqualByComparingTo("-4100.00");
		assertThat(income.get("normalBalance").decimalValue()).isEqualByComparingTo("4100.00");
		assertThat(income.get("mode").asString()).isEqualTo("POSTED");
	}

	@Test
	void undoingTheClassificationGoesBackToPendingWithTheSameEntries() {
		long itau = checking("Itaú");
		long pharmacy = category("Farmácia");
		JsonNode pending = record(itau, "-30.00", "2026-08-06").get("transaction");
		long id = pending.get("id").asLong();
		long batch = classify(id, pharmacy).ok().get("batchId").asLong();

		long undo = undo(batch).ok().get("batchId").asLong();

		JsonNode back = transaction(id);
		assertThat(back.get("pending").asBoolean()).isTrue();
		assertThat(back.get("source").isNull()).isTrue();
		assertThat(entryIds(back)).isEqualTo(entryIds(pending));
		assertThat(balance(pharmacy, "2026-08-31", "POSTED")).isEqualByComparingTo("0");

		Response again = undo(batch);
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.body().get("code").asString()).isEqualTo("CONFLICT");
		assertThat(again.body().get("message").asString()).isEqualTo("Este lote já foi desfeito");

		undo(undo).ok();
		assertThat(counterAccounts(transaction(id))).containsExactly(pharmacy);
		List<JsonNode> timeline = list(api().get("/api/transactions/{id}/history", id).ok());
		assertThat(timeline).extracting(b -> b.get("summary").asString())
			.containsExactly("Refazer: Classificar: Farmácia", "Desfazer: Classificar: Farmácia",
					"Classificar: Farmácia", "Lançamento à mão em Itaú");
	}

	@Test
	void undoingABatchThatChangedLaterAnswers409WithTheLaterBatches() {
		long inter = checking("Inter");
		long gym = category("Academia");
		long sport = category("Esporte");
		long id = record(inter, "-99.90", "2026-08-07").get("transaction").get("id").asLong();
		long first = classify(id, gym).ok().get("batchId").asLong();
		long second = classify(id, sport).ok().get("batchId").asLong();

		Response conflict = undo(first);

		assertThat(conflict.status()).isEqualTo(409);
		assertThat(conflict.body().get("code").asString()).isEqualTo("UNDO_CONFLICT");
		assertThat(conflict.body().get("message").asString()).contains("Classificar: Esporte");
		assertThat(list(conflict.body().get("conflicts"))).extracting(b -> b.get("id").asLong())
			.containsExactly(second);
		assertThat(counterAccounts(transaction(id))).containsExactly(sport);

		undo(second).ok();
		undo(first).ok();
		assertThat(transaction(id).get("pending").asBoolean()).isTrue();
	}

	@Test
	void recordingAlreadyClassifiedIsOneBatch() {
		long c6 = checking("C6");
		long bakery = category("Padaria");

		JsonNode recorded = api()
			.post(java.util.Map.of("accountId", c6, "amount", "-12.50", "postedOn", "2026-08-08", "counterAccountId",
					bakery), "/api/transactions")
			.ok();

		assertThat(counterAccounts(recorded.get("transaction"))).containsExactly(bakery);
		JsonNode batch = api().get("/api/history?limit=1").ok().get(0);
		assertThat(batch.get("id").asLong()).isEqualTo(recorded.get("batchId").asLong());
		assertThat(batch.get("summary").asString()).isEqualTo("Lançamento à mão em C6 → Padaria");
		assertThat(batch.get("undoable").asBoolean()).isTrue();

		undo(recorded.get("batchId").asLong()).ok();
		assertThat(find(recorded.get("transaction").get("id").asLong()).status()).isEqualTo(404);
		assertThat(balance(c6, "2026-08-31", "POSTED")).isEqualByComparingTo(BigDecimal.ZERO);
	}
}
