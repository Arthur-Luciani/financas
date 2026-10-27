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
		assertThat(preview.get("ruleBefore").asLong()).isEqualTo(market);
		assertThat(preview.get("ruleAfter").asLong()).isEqualTo(home);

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
	void switchingToOnlyThisKeepsTheDefaultAndLeavesTheOnesThatLeftAlongWhereTheyAre() {
		long checking = checking("Inter");
		long market = category("Feira");
		long home = category("Lar");
		long first = id(pix(checking, "-87.40", "2026-06-03", "Sacolão Verde"));
		long second = id(pix(checking, "-40.10", "2026-06-10", "Sacolão Verde"));
		review(first, Map.of("scope", "PAYEE", "accountId", market)).ok();

		JsonNode preview = previewEdit(first, home, false);
		assertThat(ids(preview.get("along"))).isEmpty();
		assertThat(ids(preview.get("staying"))).containsExactly(second);
		assertThat(preview.get("ruleBefore").asLong()).isEqualTo(market);
		// "Só esta" não mexe na regra do favorecido (ADR-0036, item 5)
		assertThat(preview.get("ruleAfter").asLong()).isEqualTo(market);

		JsonNode edited = edit(first, home, false).ok();

		assertThat(edited.get("along")).isEmpty();
		assertThat(counterAccount(transaction(first))).isEqualTo(home);
		assertThat(counterAccount(transaction(second))).isEqualTo(market);
		assertThat(defaultOf(first)).isEqualTo(market);
		List<JsonNode> june = reviewed("2026-06");
		assertThat(june).extracting(item -> item.get("how").asString()).containsExactly("ONLY_THIS", "ALONG");
		assertThat(june.get(1).get("along").get("id").asLong()).isEqualTo(first);
		// a regra do favorecido continua: a próxima segue a categoria padrão
		long next = id(pix(checking, "-9.90", "2026-06-20", "Sacolão Verde"));
		assertThat(counterAccount(transaction(next))).isEqualTo(market);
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
		assertThat(preview.get("ruleBefore").isNull()).isTrue();
		assertThat(preview.get("ruleAfter").asLong()).isEqualTo(home);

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
	void theOnesARuleClassifiesStayWhereTheyAreAndARuledOneChangesOnlyAsOnlyThis() {
		long checking = checking("Banrisul");
		long fruits = category("Frutas");
		long cleaning = category("Limpeza");
		long medicine = category("Remédios");
		long first = id(pix(checking, "-50.00", "2026-01-03", "Quitanda Boa"));
		long second = id(pix(checking, "-40.10", "2026-01-10", "Quitanda Boa"));
		review(first, Map.of("scope", "PAYEE", "accountId", fruits)).ok();
		// a regra nova não mexe na já classificada, mas pegaria a segunda se o cadastro a reaplicasse
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Quitanda Boa", "amountMin", "40.10",
				"amountMax", "40.10", "counterAccountId", medicine)).ok();
		assertThat(counterAccount(transaction(second))).isEqualTo(fruits);

		JsonNode preview = previewEdit(first, cleaning, true);
		assertThat(ids(preview.get("along"))).isEmpty();
		assertThat(ids(preview.get("staying"))).containsExactly(second);
		JsonNode edited = edit(first, cleaning, true).ok();

		assertThat(edited.get("along")).isEmpty();
		assertThat(counterAccount(transaction(first))).isEqualTo(cleaning);
		assertThat(counterAccount(transaction(second))).isEqualTo(fruits);
		assertThat(reviewed("2026-01").get(1).get("along").get("id").asLong()).isEqualTo(first);

		// a que uma regra pega não vai pela categoria padrão: só "Só esta" a muda
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Quitanda Boa", "amountMin", "50.00",
				"amountMax", "50.00", "counterAccountId", medicine)).ok();
		assertThat(edit(first, fruits, true).status()).isEqualTo(400);
		edit(first, fruits, false).ok();
		assertThat(counterAccount(transaction(first))).isEqualTo(fruits);
	}

	@Test
	void changingOneThatLeftAlongKeepsTheWholeDecisionTogether() {
		long checking = checking("Original");
		long bakery = category("Confeitaria");
		long party = category("Festa");
		long other = category("Diversos");
		long chosen = id(pix(checking, "-30.00", "2025-12-03", "Doce Lar"));
		long along = id(pix(checking, "-20.00", "2025-12-10", "Doce Lar"));
		long manual = id(pix(checking, "-10.00", "2025-12-20", "Doce Lar"));
		review(chosen, Map.of("scope", "PAYEE", "accountId", bakery)).ok();
		correct(manual, Map.of("scope", "ONLY_THIS", "accountId", other)).ok();

		JsonNode preview = previewEdit(along, party, true);
		assertThat(ids(preview.get("along"))).containsExactly(chosen);
		assertThat(ids(preview.get("staying"))).containsExactly(manual);
		edit(along, party, true).ok();

		List<JsonNode> december = reviewed("2025-12");
		assertThat(december).extracting(item -> item.get("how").asString()).containsExactly("ALONG", "PAYEE", "ALONG");
		assertThat(december.get(0).get("along").get("id").asLong()).isEqualTo(along);
		assertThat(december.get(2).get("along").get("id").asLong()).isEqualTo(along);
		assertThat(counterAccount(transaction(manual))).isEqualTo(other);
		// o grupo continua um só: mudar a manual de novo acha as outras duas
		assertThat(ids(previewEdit(manual, party, true).get("along"))).containsExactly(chosen, along);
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

		JsonNode preview = previewEdit(first, fun, false);
		assertThat(preview.get("ruleBefore").asLong()).isEqualTo(home);
		assertThat(preview.get("ruleAfter").asLong()).isEqualTo(home);
		edit(first, fun, false).ok();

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
