package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O que a decisão gravou volta na resposta (#476), para o aviso dizer o que o back fez e não o que a tela pediu: a
 * correção, a revisão, a mudança de uma revisada e a regra devolvem o {@code outcome}.
 */
class OutcomeFlowTest extends ClassificationFlowTest {

	@Test
	void onlyThisSaysTheCategoryBeforeAndAfterAndNothingElse() {
		long checking = checking("Inter");
		long market = category("Feira");
		long home = category("Lar");
		long tx = id(pix(checking, "-30.00", "2026-06-03", "Banca do Zé"));

		JsonNode first = correct(tx, Map.of("scope", "ONLY_THIS", "accountId", market)).ok().get("outcome");
		assertThat(first.get("kind").asString()).isEqualTo("ONLY_THIS");
		assertThat(absent(first, "fromAccountId")).as("pendente não tinha categoria").isTrue();
		assertThat(first.get("accountId").asLong()).isEqualTo(market);
		assertThat(first.get("extraordinary").asBoolean()).isFalse();
		assertThat(absent(first, "rule")).isTrue();
		assertThat(first.get("along").asInt()).isZero();

		JsonNode second = correct(tx, Map.of("scope", "ONLY_THIS", "accountId", home, "extraordinary", true)).ok()
			.get("outcome");
		assertThat(second.get("fromAccountId").asLong()).isEqualTo(market);
		assertThat(second.get("accountId").asLong()).isEqualTo(home);
		assertThat(second.get("extraordinary").asBoolean()).isTrue();

		JsonNode named = correct(tx, Map.of("scope", "ONLY_THIS", "title", "Pastel")).ok().get("outcome");
		assertThat(absent(named, "accountId")).as("só o nome: não gravou categoria").isTrue();
		assertThat(named.get("extraordinary").asBoolean()).as("já estava fora da rotina").isFalse();
	}

	@Test
	void aRuleFromTheTransactionSaysWhatTheNextOnesGetAndHowManyTheChangeSetChanged() {
		long checking = checking("Nubank");
		long market = category("Hortifruti");
		long first = id(pix(checking, "-12.00", "2026-05-03", "Sacolão Verde"));
		id(pix(checking, "-15.00", "2026-05-10", "Sacolão Verde"));
		id(pix(checking, "-18.00", "2026-05-17", "Sacolão Verde"));

		JsonNode outcome = correct(first, Map.of("scope", "RULE", "accountId", market, "title", "Feira da semana",
				"payeeOfTransaction", true, "rule", Map.of("direction", "OUT")))
			.ok()
			.get("outcome");

		assertThat(outcome.get("kind").asString()).isEqualTo("RULE");
		assertThat(outcome.get("accountId").asLong()).isEqualTo(market);
		assertThat(outcome.get("title").asString()).isEqualTo("Feira da semana");
		assertThat(outcome.get("payeeName").asString()).isEqualTo("Sacolão Verde");
		assertThat(outcome.get("rule").get("direction").asString()).isEqualTo("OUT");
		assertThat(outcome.get("along").asInt()).as("as duas pendentes do favorecido saíram junto").isEqualTo(2);
	}

	@Test
	void theReviewAndTheEditOfAReviewedOneSayOnlyThis() {
		long checking = checking("C6");
		long gifts = category("Presentes");
		long home = category("Reforma");
		long tx = id(pix(checking, "-80.00", "2026-03-03", "Loja Encanto"));

		JsonNode decided = review(tx, Map.of("scope", "ONLY_THIS", "accountId", gifts, "extraordinary", true)).ok()
			.get("outcome");
		assertThat(decided.get("kind").asString()).isEqualTo("ONLY_THIS");
		assertThat(decided.get("accountId").asLong()).isEqualTo(gifts);
		assertThat(decided.get("extraordinary").asBoolean()).isTrue();

		JsonNode edited = api().post(Map.of("accountId", home), "/api/review/{id}/edit", tx).ok().get("outcome");
		assertThat(edited.get("kind").asString()).isEqualTo("ONLY_THIS");
		assertThat(edited.get("fromAccountId").asLong()).isEqualTo(gifts);
		assertThat(edited.get("accountId").asLong()).isEqualTo(home);
		assertThat(edited.get("extraordinary").asBoolean()).as("o fora da rotina ficou como estava").isFalse();
	}

	@Test
	void aRuleFromTheEditorCountsTheTransactionsItClassified() {
		long checking = checking("Sicredi");
		long fuel = category("Combustível");
		id(pix(checking, "-100.00", "2026-02-03", "Posto Estrela"));
		id(pix(checking, "-120.00", "2026-02-17", "Posto Estrela"));
		id(pix(checking, "-9.00", "2026-02-18", "Padaria Sol"));

		JsonNode outcome = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Posto Estrela",
				"counterAccountId", fuel, "extraordinary", true))
			.ok()
			.get("outcome");

		assertThat(outcome.get("kind").asString()).isEqualTo("RULE");
		assertThat(outcome.get("accountId").asLong()).isEqualTo(fuel);
		assertThat(outcome.get("extraordinary").asBoolean()).isTrue();
		assertThat(absent(outcome, "payeeName")).as("sem favorecido na condição").isTrue();
		assertThat(outcome.get("rule").get("counterpartyText").asString()).isEqualTo("POSTO ESTRELA");
		assertThat(outcome.get("along").asInt()).isEqualTo(2);
	}

	private static long id(JsonNode transaction) {
		return transaction.get("id").asLong();
	}

	private static boolean absent(JsonNode node, String field) {
		return !node.has(field) || node.get(field).isNull();
	}
}
