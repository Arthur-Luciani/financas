package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.PreviewReport;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.application.transaction.TransactionRepository;

import tools.jackson.databind.JsonNode;

/**
 * O que passa por todas as transações anda em lotes (#558, etapa 5; ADR-0052, item 6): o resultado não depende do
 * tamanho do lote, nem de 1.
 */
class BatchesFlowTest extends ClassificationFlowTest {

	@Autowired
	private EditRulesUseCase editRules;

	@Autowired
	private CorrectTransactionUseCase correction;

	@Autowired
	private Reclassifier reclassifier;

	@Autowired
	private TransactionRepository transactions;

	@Test
	void thePreviewIsTheSameForAnyBatchSize() {
		long checking = checking("Santander do lote");
		long people = category("Pessoas do lote");
		long sport = category("Esporte do lote");
		createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "BELTRANO", "counterAccountId", people)).ok();
		List<Long> ids = new ArrayList<>();
		for (int day = 1; day <= 9; day++) {
			String name = day % 3 == 0 ? "Joaquim Alves" : "Beltrano Augusto";
			ids.add(pixToPerson(checking, "-" + (50 + day % 2) + ".00", "2026-08-0" + day, name).get("id").asLong());
		}
		correct(ids.get(1), Map.of("accountId", sport)).ok();

		Rule draft = new Rule(null, 0, true, Rule.Conditions.builder()
			.counterparty(new dev.financas.classification.domain.rule.TextMatch(
					dev.financas.classification.domain.rule.TextMatch.Op.CONTAINS, "BELTRANO"))
			.build(), new Rule.Actions("Futebol", sport, false));
		PreviewReport whole = editRules.preview(draft, 1000);
		assertThat(whole.changes()).isNotEmpty();
		for (int batch : new int[] { 1, 2, 4, 9 }) {
			assertThat(editRules.preview(draft, batch)).as("lote de " + batch).isEqualTo(whole);
		}

		var nickname = new CorrectTransactionUseCase.Command(ids.get(0), CorrectTransactionUseCase.Scope.PAYEE, null,
				"Beltrano", null, null, null, null, null);
		PreviewReport wholeCorrection = correction.preview(nickname, 1000);
		assertThat(wholeCorrection.changes()).isNotEmpty();
		for (int batch : new int[] { 1, 3, 9 }) {
			assertThat(correction.preview(nickname, batch)).as("correção, lote de " + batch).isEqualTo(wholeCorrection);
		}

		Map<String, Object> asked = new HashMap<>(Map.of("scope", "RULE", "accountId", sport, "title", "Futebol",
				"rule", Map.of("counterpartyOp", "IS", "counterpartyText", "Beltrano Augusto")));
		JsonNode http = previewCorrection(ids.get(0), asked);
		assertThat(http.get("matchCount").asInt()).isGreaterThanOrEqualTo(6);
	}

	@Test
	void reapplyingAndRefreshingInBatchesOfOneGiveTheSameResolutionsAsInOneGo() {
		long checking = checking("Itaú do lote");
		long people = category("Pessoas do refazer");
		List<Long> ids = new ArrayList<>();
		for (int day = 1; day <= 6; day++) {
			ids.add(pixToPerson(checking, "-10.00", "2026-08-0" + day, "Beltrano Augusto").get("id").asLong());
		}
		createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "BELTRANO", "counterAccountId", people)).ok();

		reclassifier.refreshResolutions(null, 1);
		assertThat(reclassifier.reapply(1)).isEmpty();
		assertThat(reclassifier.reapplyAll(1)).isEmpty();
		for (long id : ids) {
			assertThat(counterAccount(transaction(id))).isEqualTo(people);
			assertThat(transactions.findExisting(id).isPending()).isFalse();
		}
	}
}
