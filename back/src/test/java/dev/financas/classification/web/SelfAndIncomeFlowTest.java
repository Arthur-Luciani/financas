package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O automático (ADR-0014, itens 5, 7 e 12): saída para "sou eu" é transferência, fora do gasto;
 * entrada vira Receitas, rendimento vira Rendimentos; entrada de "sou eu" fica para a revisão.
 */
class SelfAndIncomeFlowTest extends ClassificationFlowTest {

	@Test
	void anOutflowToSelfIsATransferAndNotSpending() {
		long checking = checking("Santander");
		JsonNode before = pix(checking, "-500.00", "2026-08-02", "Joaquim Pedro Alves Barro");
		assertThat(pending(before)).isTrue();
		long me = api().post(Map.of("name", "Joaquim Pedro Alves Barro"), "/api/payees").ok().get("payee").get("id")
			.asLong();

		// "sou eu" não existe: a regra do favorecido para uma conta sua já é uma transferência
		long ownUntracked = systemAccount("OWN_UNTRACKED");
		api().put(new HashMap<>(Map.of("defaultAccountId", ownUntracked)), "/api/payees/{id}", me).ok();

		JsonNode reclassified = transaction(before.get("id").asLong());
		assertThat(counterAccount(reclassified)).isEqualTo(ownUntracked);
		assertThat(reclassified.get("source").asString()).isEqualTo("RULE");
		assertThat(natures(reclassified)).containsExactly("TRANSFER");

		JsonNode next = pix(checking, "-300.00", "2026-08-09", "JOAQUIM PEDRO ALVES BARRO");
		assertThat(natures(next)).containsExactly("TRANSFER");
		// a regra sem direção vale também para a entrada dele: é a transferência dos dois lados
		JsonNode inflow = pix(checking, "4100.00", "2026-08-05", "Joaquim Pedro Alves Barro");
		assertThat(counterAccount(inflow)).isEqualTo(ownUntracked);
		assertThat(natures(inflow)).containsExactly("TRANSFER");

		// tirar a regra do favorecido não mexe no que já foi classificado (ADR-0033, item 3)
		api().put(new HashMap<>(), "/api/payees/{id}", me).ok();
		assertThat(counterAccount(transaction(next.get("id").asLong()))).isEqualTo(ownUntracked);
		assertThat(pending(pix(checking, "-80.00", "2026-08-12", "Joaquim Pedro Alves Barro"))).isTrue();
	}

	@Test
	void anInflowIsIncomeAndAYieldIsYield() {
		long checking = checking("Itaú");

		JsonNode income = pix(checking, "40.00", "2026-08-03", "Fulano de Tal");
		JsonNode yield = record(checking, "0.57", "2026-08-31", "YIELD", "REMUNERACAO APLICACAO", null);

		assertThat(counterAccount(income)).isEqualTo(systemAccount("INCOME"));
		assertThat(income.get("source").asString()).isEqualTo("AUTO");
		assertThat(natures(income)).containsExactly("INCOME");
		assertThat(counterAccount(yield)).isEqualTo(systemAccount("YIELD"));
		assertThat(resolution(yield.get("id").asLong()).get("name").asString()).isEqualTo("Remuneracao Aplicacao");
	}
}
