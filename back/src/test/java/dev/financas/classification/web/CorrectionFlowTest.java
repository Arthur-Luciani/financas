package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A correção e o cadastro no tempo: arquivar mantém o histórico, desfazer uma regra deixa onde está o
 * que ela classificou depois (ADR-0033, item 3), editar a regra pela sidebar não apaga o que não veio, e o extraordinário.
 */
class CorrectionFlowTest extends ClassificationFlowTest {

	@Test
	void archivingACategoryKeepsWhatIsAlreadyInIt() {
		long checking = checking("Santander");
		long sport = category("Esporte");
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Quadra Society", "counterAccountId", sport))
			.ok();
		JsonNode game = pix(checking, "-60.00", "2026-08-02", "Quadra Society");
		assertThat(counterAccount(game)).isEqualTo(sport);

		api().patch(Map.of("archived", true), "/api/accounts/{id}", sport).ok();

		assertThat(counterAccount(transaction(game.get("id").asLong()))).isEqualTo(sport);
		assertThat(pending(pix(checking, "-60.00", "2026-08-09", "Quadra Society"))).isTrue();
	}

	@Test
	void undoingARuleRestoresWhatItsChangeSetChangedAndLeavesWhatItClassifiedLater() {
		long checking = checking("Itaú");
		long market = category("Mercado");
		JsonNode before = pix(checking, "-15.00", "2026-08-02", "Feira Livre");
		long changeSet = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Feira Livre", "counterAccountId",
				market)).ok().get("changeSetId").asLong();
		assertThat(counterAccount(transaction(before.get("id").asLong()))).isEqualTo(market);
		JsonNode later = pix(checking, "-25.00", "2026-08-03", "Feira Livre");
		assertThat(counterAccount(later)).isEqualTo(market);

		undo(changeSet).ok();

		assertThat(pending(transaction(before.get("id").asLong()))).isTrue();
		assertThat(counterAccount(transaction(later.get("id").asLong()))).isEqualTo(market);
		assertThat(resolution(later.get("id").asLong()).get("accountRuleId").isNull()).isTrue();
	}

	@Test
	void editingTheFollowedRuleFromTheSidebarKeepsWhatWasNotSent() {
		long checking = checking("Inter");
		long sport = category("Futebol");
		long hobbies = category("Lazer");
		JsonNode game = pixToPerson(checking, "-55.00", "2026-08-04", "Beltrano Souza");
		correct(game.get("id").asLong(), Map.of("scope", "RULE", "accountId", sport, "title", "Pelada", "rule",
				Map.of("counterpartyOp", "IS", "counterpartyText", "Beltrano Souza"))).ok();

		JsonNode changed = correct(game.get("id").asLong(), Map.of("scope", "RULE", "accountId", hobbies, "rule",
				Map.of("counterpartyOp", "IS", "counterpartyText", "Beltrano Souza"))).ok();

		assertThat(counterAccount(changed.get("transaction"))).isEqualTo(hobbies);
		assertThat(changed.get("resolution").get("name").asString()).isEqualTo("Pelada");
	}

	@Test
	void extraordinaryNeedsAnAccountOnAPendingOneAndWorksOnAJoinedReversal() {
		long checking = checking("Nubank");
		JsonNode pendingOne = pix(checking, "-3200.00", "2026-08-05", "Loja de Música");

		var refused = correct(pendingOne.get("id").asLong(), Map.of("extraordinary", true));
		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Escolha a categoria para marcar como fora da rotina");

		pix(checking, "-22.57", "2026-08-06", "Loja X");
		JsonNode reversal = record(checking, "22.57", "2026-08-07", "REVERSAL", "PIX DEVOLVIDO", Map.of("name", "Loja X"));
		Map<String, Object> extraordinary = new HashMap<>(Map.of("extraordinary", true));
		JsonNode marked = correct(reversal.get("id").asLong(), extraordinary).ok();

		assertThat(marked.get("transaction").get("extraordinary").asBoolean()).isTrue();
		assertThat(marked.get("transaction").get("source").asString()).isEqualTo("AUTO");
	}

	@Test
	void theRuleAndItsRefusalsSpeakTheScreenVocabulary() {
		long checking = checking("Banco Lilás");
		long music = category("Música");
		JsonNode tx = pix(checking, "-3200.00", "2026-08-05", "Estúdio Sem Categoria");

		var refused = correct(tx.get("id").asLong(), Map.of("scope", "PAYEE", "extraordinary", true));
		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Escolha a categoria para marcar como fora da rotina");

		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja de Discos", "counterAccountId", music,
				"extraordinary", true)).ok();
		assertThat(api().get("/api/history?limit=1").ok().get("changeSets").get(0).get("summary").asString())
			.isEqualTo("Regra criada: nome é LOJA DE DISCOS → Música · fora da rotina");
	}
}
