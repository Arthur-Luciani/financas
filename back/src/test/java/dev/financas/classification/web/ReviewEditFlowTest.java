package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.boot.support.Api.Response;
import tools.jackson.databind.JsonNode;

/**
 * Mudar uma revisada na própria revisão (ADR-0033, item 5): num lote novo, muda esta, as do mesmo lote de
 * revisão (com "Sempre para") e a categoria padrão do favorecido, e nenhuma outra já classificada. A
 * prévia diz o mesmo que a mudança faz.
 */
class ReviewEditFlowTest extends ClassificationFlowTest {

	@Test
	void changingAnAlwaysDecisionMovesThisTheOnesThatLeftAlongAndTheDefaultAndNothingElse() {
		long checking = checking("Santander");
		long market = category("Mercado");
		long home = category("Casa");
		long first = id(pix(checking, "-87.40", "2026-08-03", "Primor Supermerca"));
		long second = id(pix(checking, "-40.10", "2026-08-10", "Primor Supermerca"));
		long july = id(pix(checking, "-12.00", "2026-07-20", "Primor Supermerca"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();
		// chega depois e entra sozinha pela categoria padrão: não é do lote da revisão
		long later = id(pix(checking, "-15.00", "2026-08-20", "Primor Supermerca"));
		assertThat(counterAccount(transaction(later))).isEqualTo(market);

		JsonNode preview = previewEdit(first, home, true);
		assertThat(ids(preview.get("along"))).containsExactly(second, july);
		assertThat(ids(preview.get("staying"))).isEmpty();
		assertThat(ids(preview.get("pending"))).isEmpty();
		assertThat(preview.get("payeeName").asString()).isEqualTo("Primor Supermerca");
		assertThat(preview.get("defaultBefore").asLong()).isEqualTo(market);
		assertThat(preview.get("defaultAfter").asLong()).isEqualTo(home);

		JsonNode edited = edit(first, home, true).ok();

		assertThat(edited.get("along")).extracting(JsonNode::asLong).containsExactly(second, july);
		assertThat(edited.get("leftTheQueue")).isEmpty();
		assertThat(counterAccount(edited.get("transaction"))).isEqualTo(home);
		assertThat(counterAccount(transaction(second))).isEqualTo(home);
		assertThat(counterAccount(transaction(july))).isEqualTo(home);
		assertThat(counterAccount(transaction(later))).isEqualTo(market);
		assertThat(defaultOf(first)).isEqualTo(home);
		List<JsonNode> august = reviewed("2026-08");
		assertThat(august).extracting(item -> id(item.get("transaction"))).containsExactly(first, second);
		assertThat(august).extracting(item -> item.get("how").asString()).containsExactly("PAYEE", "ALONG");

		undo(edited.get("batchId").asLong()).ok();

		assertThat(counterAccount(transaction(first))).isEqualTo(market);
		assertThat(counterAccount(transaction(second))).isEqualTo(market);
		assertThat(defaultOf(first)).isEqualTo(market);
		assertThat(reviewed("2026-08")).extracting(item -> item.get("how").asString()).containsExactly("PAYEE", "ALONG");
	}

	@Test
	void switchingToOnlyThisDropsTheDefaultAndLeavesTheOnesThatLeftAlongWhereTheyAre() {
		long checking = checking("Inter");
		long market = category("Feira");
		long home = category("Lar");
		long first = id(pix(checking, "-87.40", "2026-06-03", "Sacolão Verde"));
		long second = id(pix(checking, "-40.10", "2026-06-10", "Sacolão Verde"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();

		JsonNode preview = previewEdit(first, home, false);
		assertThat(ids(preview.get("along"))).isEmpty();
		assertThat(ids(preview.get("staying"))).containsExactly(second);
		assertThat(preview.get("defaultBefore").asLong()).isEqualTo(market);
		assertThat(preview.get("defaultAfter").isNull()).isTrue();

		JsonNode edited = edit(first, home, false).ok();

		assertThat(edited.get("along")).isEmpty();
		assertThat(counterAccount(transaction(first))).isEqualTo(home);
		assertThat(counterAccount(transaction(second))).isEqualTo(market);
		assertThat(defaultOf(first)).isNull();
		List<JsonNode> june = reviewed("2026-06");
		assertThat(june).extracting(item -> item.get("how").asString()).containsExactly("ONLY_THIS", "ALONG");
		assertThat(june.get(1).get("along").get("id").asLong()).isEqualTo(first);
		// sem categoria padrão, a próxima volta para a revisão
		long next = id(pix(checking, "-9.90", "2026-06-20", "Sacolão Verde"));
		assertThat(pending(transaction(next))).isTrue();
	}

	@Test
	void switchingFromOnlyThisToAlwaysTakesThePendingOfThePayeeAlong() {
		long checking = checking("Itaú");
		long market = category("Padaria");
		long home = category("Obras");
		long first = id(pix(checking, "-87.40", "2026-05-03", "Pão Dourado"));
		long second = id(pix(checking, "-40.10", "2026-05-10", "Pão Dourado"));
		review(first, Map.of("scope", "ONLY_THIS", "accountId", market)).ok();

		JsonNode preview = previewEdit(first, home, true);
		assertThat(ids(preview.get("along"))).isEmpty();
		assertThat(ids(preview.get("pending"))).containsExactly(second);
		assertThat(preview.get("defaultBefore").isNull()).isTrue();
		assertThat(preview.get("defaultAfter").asLong()).isEqualTo(home);

		JsonNode edited = edit(first, home, true).ok();

		assertThat(edited.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second);
		assertThat(counterAccount(transaction(second))).isEqualTo(home);
		assertThat(queue("2026-05")).isEmpty();
		List<JsonNode> may = reviewed("2026-05");
		assertThat(may).extracting(item -> item.get("how").asString()).containsExactly("PAYEE", "ALONG");
		assertThat(may.get(1).get("along").get("id").asLong()).isEqualTo(first);
	}

	@Test
	void changingOneThatLeftAlongMakesItTheChosenOne() {
		long checking = checking("Nubank");
		long market = category("Açougue");
		long home = category("Jardim");
		long first = id(pix(checking, "-87.40", "2026-04-03", "Boi Nobre"));
		long second = id(pix(checking, "-40.10", "2026-04-10", "Boi Nobre"));
		long third = id(pix(checking, "-12.00", "2026-04-20", "Boi Nobre"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();

		assertThat(ids(previewEdit(second, home, true).get("along"))).containsExactly(first, third);
		JsonNode edited = edit(second, home, true).ok();

		assertThat(edited.get("along")).extracting(JsonNode::asLong).containsExactly(first, third);
		List<JsonNode> april = reviewed("2026-04");
		assertThat(april).extracting(item -> item.get("how").asString()).containsExactly("ALONG", "PAYEE", "ALONG");
		assertThat(april.get(0).get("along").get("id").asLong()).isEqualTo(second);
		assertThat(april.get(2).get("along").get("id").asLong()).isEqualTo(second);
		assertThat(counterAccount(transaction(first))).isEqualTo(home);
	}

	@Test
	void theOutOfRoutineOfThisStays() {
		long checking = checking("C6");
		long gifts = category("Presentes");
		long home = category("Reforma");
		long chosen = id(pix(checking, "-80.00", "2026-03-03", "Loja Encanto"));
		review(chosen, Map.of("scope", "PAYEE", "accountId", gifts, "extraordinary", true)).ok();

		edit(chosen, home, true).ok();

		JsonNode tx = transaction(chosen);
		assertThat(counterAccount(tx)).isEqualTo(home);
		assertThat(tx.get("extraordinary").asBoolean()).isTrue();
		assertThat(defaultOf(chosen)).isEqualTo(home);
	}

	@Test
	void onlyAReviewedOneIsChangedHere() {
		long checking = checking("BB");
		long market = category("Bancas");
		long waiting = id(pix(checking, "-10.00", "2026-02-03", "Padaria Sol"));
		long corrected = id(pix(checking, "-20.00", "2026-02-04", "Banca Lua"));
		correct(corrected, Map.of("scope", "ONLY_THIS", "accountId", market)).ok();

		assertThat(edit(waiting, market, false).status()).isEqualTo(400);
		assertThat(edit(corrected, market, false).status()).isEqualTo(400);
		assertThat(api().post(Map.of("accountId", market), "/api/review/{id}/edit", corrected).status())
			.isEqualTo(400);
	}

	private JsonNode previewEdit(long id, long accountId, boolean remember) {
		return api().post(Map.of("accountId", accountId, "remember", remember), "/api/review/{id}/edit/preview", id)
			.ok();
	}

	private Response edit(long id, long accountId, boolean remember) {
		return api().post(Map.of("accountId", accountId, "remember", remember), "/api/review/{id}/edit", id);
	}

	/** A categoria padrão do favorecido desta transação. */
	private Long defaultOf(long transactionId) {
		long payeeId = resolution(transactionId).get("payeeId").asLong();
		JsonNode found = payees().stream().filter(p -> p.get("id").asLong() == payeeId).findFirst().orElseThrow();
		return found.get("defaultAccountId").isNull() ? null : found.get("defaultAccountId").asLong();
	}

	private static List<Long> ids(JsonNode alike) {
		return list(alike).stream().map(a -> a.get("id").asLong()).toList();
	}

	private static long id(JsonNode transaction) {
		return transaction.get("id").asLong();
	}
}
