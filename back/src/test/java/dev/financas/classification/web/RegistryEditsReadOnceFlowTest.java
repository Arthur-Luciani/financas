package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.StandardizePayeeNamesUseCase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.ledger.application.transaction.ClassifyTransactionUseCase;

/**
 * As gravações do cadastro sem comando repetido (#565, etapa 7): o favorecido editado e o que a tela mostra dele numa
 * transação só (as regras e as empresas que o fechamento da alteração leu não se releem), as contas das regras de quem
 * junta e as das partes de uma divisão numa leitura, e o "Padronizar nomes" sem a leitura a mais do lote vazio.
 */
class RegistryEditsReadOnceFlowTest extends ClassificationFlowTest {

	@Autowired
	EditPayeesUseCase payees;

	@Autowired
	StandardizePayeeNamesUseCase standardize;

	@Autowired
	ClassifyTransactionUseCase classify;

	@Test
	void creatingThePayeeOfATransactionAndShowingItReadsNothingTwice() {
		long checking = checking("Conta do cadastro");
		long id = pix(checking, "-12.00", "2026-08-03", "PADARIA DO CENTRO").get("id").asLong();

		EditPayeesUseCase.Shown shown = repeatedFree(() -> payees.shown(() -> payees.createFor(id)));

		assertThat(shown.recorded().value().label()).isEqualTo("PADARIA DO CENTRO");
	}

	@Test
	void mergingAPayeeChecksTheAccountsOfItsRulesInOneRead() {
		long checking = checking("Conta da junção");
		long bread = category("Pães");
		long sweets = category("Doces");
		pix(checking, "-8.00", "2026-08-03", "PADARIA A");
		pix(checking, "-9.00", "2026-08-04", "PADARIA B");
		Payee a = payees.createForName("PADARIA A").value();
		Payee b = payees.createForName("PADARIA B").value();
		payeeRule(a.id(), bread);
		createRule(Map.of("payeeId", b.id(), "counterAccountId", sweets, "direction", "IN")).ok();

		EditPayeesUseCase.Shown shown = repeatedFree(() -> payees.shown(() -> payees.merge(a.id(), b.id())));

		assertThat(shown.recorded().value().identifiers()).hasSize(2);
	}

	@Test
	void splittingATransactionReadsTheAccountsOfThePartsOnce() {
		long checking = checking("Conta da divisão");
		long food = category("Feira");
		long home = category("Casa");
		long id = pix(checking, "-30.00", "2026-08-03", "MERCADINHO").get("id").asLong();

		repeatedFree(() -> classify.split(id, List.of(new ClassifyTransactionUseCase.Part(food, new BigDecimal("10.00")),
				new ClassifyTransactionUseCase.Part(home, new BigDecimal("20.00")))));

		assertThat(natures(transaction(id))).isNotEmpty();
	}

	@Test
	void standardizingNamesReadsThePayeesOnceWhenTheyFitInABatch() {
		long checking = checking("Conta dos nomes");
		pix(checking, "-5.00", "2026-08-03", "MERCADO BOM PRECO");
		payees.createForName("MERCADO BOM PRECO");

		int count = repeatedFree(() -> standardize.apply()).value();

		assertThat(count).isPositive();
	}

	/** Roda o trabalho numa unidade e confere que o sensor de comando repetido não acha nada nela. */
	private <T> T repeatedFree(Supplier<T> work) {
		T result;
		WorkUnit unit = WorkUnit.open("cadastro");
		try {
			result = work.get();
		}
		finally {
			unit.close();
		}
		List<Finding> findings = RepeatedStatementSensor.findings(unit);
		assertThat(findings).extracting(Finding::line).isEmpty();
		return result;
	}

}
