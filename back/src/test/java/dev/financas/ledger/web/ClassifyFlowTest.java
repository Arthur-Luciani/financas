package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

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

		assertThat(recorded.get("changeSetId").isNumber()).isTrue();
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
		long salary = api().post(Map.of("name", "Salário", "type", "CATEGORY", "klass", "INCOME"),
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
		long changeSet = classify(id, pharmacy).ok().get("changeSetId").asLong();

		long undo = undo(changeSet).ok().get("changeSetId").asLong();

		JsonNode back = transaction(id);
		assertThat(back.get("pending").asBoolean()).isTrue();
		assertThat(back.get("source").isNull()).isTrue();
		assertThat(entryIds(back)).isEqualTo(entryIds(pending));
		assertThat(balance(pharmacy, "2026-08-31", "POSTED")).isEqualByComparingTo("0");

		Response again = undo(changeSet);
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.body().get("code").asString()).isEqualTo("CONFLICT");
		assertThat(again.body().get("message").asString()).isEqualTo("Esta alteração já foi desfeita");

		undo(undo).ok();
		assertThat(counterAccounts(transaction(id))).containsExactly(pharmacy);
		List<JsonNode> timeline = list(api().get("/api/transactions/{id}/history", id).ok());
		assertThat(timeline).extracting(b -> b.get("summary").asString())
			.containsExactly("Refazer: Classificar: Farmácia", "Desfazer: Classificar: Farmácia",
					"Classificar: Farmácia", "Lançamento à mão em Itaú");
	}

	@Test
	void undoingAChangeSetThatChangedLaterAnswers409WithTheLaterChangeSets() {
		long inter = checking("Inter");
		long gym = category("Academia");
		long sport = category("Esporte");
		long id = record(inter, "-99.90", "2026-08-07").get("transaction").get("id").asLong();
		long first = classify(id, gym).ok().get("changeSetId").asLong();
		long second = classify(id, sport).ok().get("changeSetId").asLong();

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
	void theConflictListsOnlyTheLaterChangeSetsThatStillHaveEffect() {
		long sicredi = checking("Sicredi");
		long id = record(sicredi, "-15.00", "2026-08-16").get("transaction").get("id").asLong();
		long first = edit(id, "Primeiro");
		long second = edit(id, "Segundo");
		long third = edit(id, "Terceiro");
		undo(third).ok();

		Response conflict = undo(first);

		assertThat(conflict.status()).isEqualTo(409);
		assertThat(list(conflict.body().get("conflicts"))).extracting(b -> b.get("id").asLong())
			.containsExactly(second);
		assertThat(conflict.body().get("message").asString()).isEqualTo("Algo desta alteração mudou depois. Desfaça antes: Editar: nome Segundo");
	}

	@Test
	void redoingAClassificationIntoACategoryThatNoLongerExistsIsRefusedWithTheReason() {
		long banrisul = checking("Banrisul");
		JsonNode created = api().post(Map.of("name", "Passageira", "type", "CATEGORY", "klass", "EXPENSE"),
				"/api/accounts").ok();
		long category = created.get("account").get("id").asLong();
		long id = record(banrisul, "-40.00", "2026-08-17").get("transaction").get("id").asLong();
		long classified = classify(id, category).ok().get("changeSetId").asLong();
		long unclassified = undo(classified).ok().get("changeSetId").asLong();
		undo(created.get("changeSetId").asLong()).ok();

		Response redo = undo(unclassified);

		assertThat(redo.status()).isEqualTo(409);
		assertThat(redo.body().get("message").asString())
			.isEqualTo("A conta " + category + " não existe mais: refaça antes a alteração que a criou");
		assertThat(transaction(id).get("pending").asBoolean()).isTrue();
	}

	private long edit(long id, String title) {
		return api().patch(Map.of("title", title), "/api/transactions/{id}", id).ok().get("changeSetId").asLong();
	}

	@Test
	void splittingInTwoCategoriesAndUndoing() {
		long bradesco = checking("Bradesco");
		long food = category("Comida");
		long cleaning = category("Limpeza");
		long id = record(bradesco, "-100.00", "2026-08-14").get("transaction").get("id").asLong();

		JsonNode split = api().post(Map.of("parts", List.of(Map.of("accountId", food, "amount", "70.00"),
				Map.of("accountId", cleaning, "amount", "30.00"))), "/api/transactions/{id}/split", id).ok();

		assertThat(counterAccounts(split.get("transaction"))).containsExactly(food, cleaning);
		assertThat(balance(cleaning, "2026-08-31", "POSTED")).isEqualByComparingTo("30.00");

		Response wrong = api().post(Map.of("parts", List.of(Map.of("accountId", food, "amount", "90.00"))),
				"/api/transactions/{id}/split", id);
		assertThat(wrong.status()).isEqualTo(400);
		assertThat(wrong.body().get("message").asString()).isEqualTo("A divisão soma 90.00 e deveria somar 100.00");

		undo(split.get("changeSetId").asLong()).ok();
		assertThat(transaction(id).get("pending").asBoolean()).isTrue();
	}

	@Test
	void titleNoteAndExtraordinaryAreDecisionsThatAreUndone() {
		long santander = checking("Santander música");
		long id = record(santander, "-3200.00", "2026-08-15").get("transaction").get("id").asLong();

		JsonNode edited = api()
			.patch(Map.of("title", "Bateria", "note", "parcela única", "extraordinary", true),
					"/api/transactions/{id}", id)
			.ok();

		JsonNode tx = edited.get("transaction");
		assertThat(tx.get("title").asString()).isEqualTo("Bateria");
		assertThat(tx.get("note").asString()).isEqualTo("parcela única");
		assertThat(tx.get("extraordinary").asBoolean()).isTrue();
		assertThat(api().get("/api/history?limit=1").ok().get("changeSets").get(0).get("summary").asString())
			.as("o resumo da alteração fala o vocabulário da tela (ADR-0027, item 5)")
			.isEqualTo("Editar: nome Bateria, anotação, fora da rotina");

		JsonNode cleared = api().patch(Map.of("note", ""), "/api/transactions/{id}", id).ok();
		assertThat(cleared.get("transaction").get("note").isNull()).isTrue();
		assertThat(cleared.get("transaction").get("title").asString()).isEqualTo("Bateria");

		assertThat(undo(edited.get("changeSetId").asLong()).status()).isEqualTo(409);
		undo(cleared.get("changeSetId").asLong()).ok();
		undo(edited.get("changeSetId").asLong()).ok();

		JsonNode back = transaction(id);
		assertThat(back.get("title").isNull()).isTrue();
		assertThat(back.get("note").isNull()).isTrue();
		assertThat(back.get("extraordinary").asBoolean()).isFalse();
	}

	@Test
	void recordingAlreadyClassifiedIsOneChangeSet() {
		long c6 = checking("C6");
		long bakery = category("Padaria");

		JsonNode recorded = api()
			.post(Map.of("accountId", c6, "amount", "-12.50", "postedOn", "2026-08-08", "counterAccountId",
					bakery), "/api/transactions")
			.ok();

		assertThat(counterAccounts(recorded.get("transaction"))).containsExactly(bakery);
		JsonNode changeSet = api().get("/api/history?limit=1").ok().get("changeSets").get(0);
		assertThat(changeSet.get("id").asLong()).isEqualTo(recorded.get("changeSetId").asLong());
		assertThat(changeSet.get("summary").asString()).isEqualTo("Lançamento à mão em C6 → Padaria");
		assertThat(changeSet.get("undoable").asBoolean()).isTrue();

		undo(recorded.get("changeSetId").asLong()).ok();
		assertThat(find(recorded.get("transaction").get("id").asLong()).status()).isEqualTo(404);
		assertThat(balance(c6, "2026-08-31", "POSTED")).isEqualByComparingTo(BigDecimal.ZERO);
	}
}
