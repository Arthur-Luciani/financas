package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.boot.support.Api.Response;
import tools.jackson.databind.JsonNode;

/**
 * Mudar uma revisada na própria revisão (ADR-0033, item 5): numa alteração nova, muda só esta; as da mesma alteração de
 * revisão, a regra do favorecido e as outras já classificadas ficam como estão. A prévia diz o mesmo que a
 * mudança faz.
 */
class ReviewEditFlowTest extends ClassificationFlowTest {

	@Test
	void changingAReviewedOneChangesOnlyThisKeepsTheDefaultAndTheOnesThatLeftAlongAndUndoBringsItBack() {
		long checking = checking("Inter");
		long market = category("Feira");
		long home = category("Lar");
		long first = id(pix(checking, "-87.40", "2026-06-03", "Sacolão Verde"));
		long second = id(pix(checking, "-40.10", "2026-06-10", "Sacolão Verde"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();
		long waiting = id(pix(checking, "-9.00", "2026-06-25", "Outro Lugar"));
		List<Long> queueBefore = queueIds("2026-06");
		assertThat(queueBefore).contains(waiting);
		assertThat(reviewed("2026-06")).allSatisfy(item -> assertThat(item.has("remember")).isFalse());

		JsonNode preview = previewEdit(first, home);
		assertThat(ids(preview.get("staying"))).containsExactly(second);
		assertThat(preview.get("payeeName").asString()).isEqualTo("Sacolão Verde");
		assertThat(preview.get("ruleBefore").asLong()).isEqualTo(market);
		assertThat(preview.has("along")).isFalse();
		assertThat(preview.has("pending")).isFalse();
		assertThat(preview.has("ruleAfter")).isFalse();

		JsonNode edited = edit(first, home).ok();

		assertThat(edited.has("along")).isFalse();
		assertThat(edited.has("leftTheQueue")).isFalse();
		assertThat(queueIds("2026-06")).isEqualTo(queueBefore);
		assertThat(counterAccount(transaction(first))).isEqualTo(home);
		assertThat(counterAccount(transaction(second))).isEqualTo(market);
		assertThat(defaultOf(first)).isEqualTo(market);
		List<JsonNode> june = reviewed("2026-06");
		assertThat(june).extracting(item -> item.get("how").asString()).containsExactly("ONLY_THIS", "ALONG");
		assertThat(june.get(1).get("along").get("id").asLong()).isEqualTo(first);
		// a regra do favorecido continua: a próxima segue a categoria padrão
		long next = id(pix(checking, "-9.90", "2026-06-20", "Sacolão Verde"));
		assertThat(counterAccount(transaction(next))).isEqualTo(market);

		undo(edited.get("changeSetId").asLong()).ok();

		assertThat(counterAccount(transaction(first))).isEqualTo(market);
		assertThat(reviewed("2026-06")).extracting(item -> item.get("how").asString())
			.containsExactly("PAYEE", "ALONG");
	}

	@Test
	void changingOneThatLeftAlongMakesItTheChosenAndTheOthersOfTheGroupStay() {
		long checking = checking("Nubank");
		long market = category("Açougue");
		long home = category("Jardim");
		long first = id(pix(checking, "-87.40", "2026-04-03", "Boi Nobre"));
		long second = id(pix(checking, "-40.10", "2026-04-10", "Boi Nobre"));
		long third = id(pix(checking, "-12.00", "2026-04-20", "Boi Nobre"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();

		assertThat(ids(previewEdit(second, home).get("staying"))).containsExactly(first, third);
		edit(second, home).ok();

		assertThat(counterAccount(transaction(second))).isEqualTo(home);
		assertThat(counterAccount(transaction(first))).isEqualTo(market);
		assertThat(counterAccount(transaction(third))).isEqualTo(market);
		assertThat(reviewed("2026-04")).extracting(item -> item.get("how").asString())
			.containsExactly("PAYEE", "ONLY_THIS", "ALONG");
	}

	@Test
	void theOutOfRoutineOfThisStays() {
		long checking = checking("C6");
		long gifts = category("Presentes");
		long home = category("Reforma");
		long chosen = id(pix(checking, "-80.00", "2026-03-03", "Loja Encanto"));
		review(chosen, Map.of("scope", "PAYEE", "accountId", gifts, "extraordinary", true)).ok();

		edit(chosen, home).ok();

		JsonNode tx = transaction(chosen);
		assertThat(counterAccount(tx)).isEqualTo(home);
		assertThat(tx.get("extraordinary").asBoolean()).isTrue();
	}

	@Test
	void aReviewedOneThatARuleClassifiesBecomesManualAndTheRuleStays() {
		long checking = checking("Banrisul");
		long fruits = category("Frutas");
		long cleaning = category("Limpeza");
		long first = id(pix(checking, "-50.00", "2026-01-03", "Quitanda Boa"));
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Quitanda Boa", "amountMin", "50.00",
				"amountMax", "50.00", "counterAccountId", fruits)).ok();
		review(first, Map.of("scope", "ONLY_THIS", "accountId", fruits)).ok();
		int rulesBefore = rules().size();

		edit(first, cleaning).ok();

		assertThat(counterAccount(transaction(first))).isEqualTo(cleaning);
		assertThat(rules()).hasSize(rulesBefore);
	}

	@Test
	void onlyThisKeepsADefaultThatAnotherDecisionGaveLater() {
		long checking = checking("Sicredi");
		long market = category("Empório");
		long home = category("Casa e Mesa");
		long fun = category("Passeios");
		long first = id(pix(checking, "-50.00", "2025-11-03", "Armazém Sul"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();
		long later = id(pix(checking, "-25.00", "2025-11-20", "Armazém Sul"));
		correct(later, Map.of("scope", "PAYEE", "accountId", home)).ok();

		assertThat(previewEdit(first, fun).get("ruleBefore").asLong()).isEqualTo(home);
		edit(first, fun).ok();

		assertThat(defaultOf(first)).isEqualTo(home);
		assertThat(counterAccount(transaction(first))).isEqualTo(fun);
	}

	@Test
	void onlyAReviewedOneIsChangedHere() {
		long checking = checking("BB");
		long market = category("Bancas");
		long waiting = id(pix(checking, "-10.00", "2026-02-03", "Padaria Sol"));
		long corrected = id(pix(checking, "-20.00", "2026-02-04", "Banca Lua"));
		correct(corrected, Map.of("scope", "ONLY_THIS", "accountId", market)).ok();

		assertThat(edit(waiting, market).status()).isEqualTo(400);
		assertThat(edit(corrected, market).status()).isEqualTo(400);
		assertThat(api().post(Map.of(), "/api/review/{id}/edit", corrected).status()).isEqualTo(400);
	}

	private List<Long> queueIds(String month) {
		return queue(month).stream().map(item -> id(item.get("transaction"))).toList();
	}

	private JsonNode previewEdit(long id, long accountId) {
		return api().post(Map.of("accountId", accountId), "/api/review/{id}/edit/preview", id).ok();
	}

	private Response edit(long id, long accountId) {
		return api().post(Map.of("accountId", accountId), "/api/review/{id}/edit", id);
	}

	/** A conta da regra do favorecido desta transação; nula sem regra. */
	private Long defaultOf(long transactionId) {
		long payeeId = resolution(transactionId).get("payeeId").asLong();
		return rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> rule.path("payeeId").asLong(-1) == payeeId && !rule.path("counterAccountId").isNull())
			.map(rule -> rule.get("counterAccountId").asLong())
			.findFirst()
			.orElse(null);
	}

	private static List<Long> ids(JsonNode alike) {
		return list(alike).stream().map(a -> a.get("id").asLong()).toList();
	}

	private static long id(JsonNode transaction) {
		return transaction.get("id").asLong();
	}
}
