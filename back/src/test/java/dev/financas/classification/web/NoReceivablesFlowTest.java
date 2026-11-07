package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** Sem nenhuma conta a receber, o bloco do Início está vazio (banco próprio, sem rachas). */
class NoReceivablesFlowTest extends ClassificationFlowTest {

	@Test
	void listsNothingAndTotalsZeroWithoutReceivableAccounts() {
		JsonNode result = api().get("/api/receivables").ok();

		assertThat(list(result.get("debtors"))).isEmpty();
		assertThat(result.get("total").decimalValue()).isEqualByComparingTo("0");
	}
}
