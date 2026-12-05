package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

/**
 * Desfazer a alteração da demonstração, na Atividade (ADR-0024, item 3). Fica numa classe à parte porque depois de
 * "Sincronizar agora" a alteração não se desfaz mais: as categorias já têm lançamentos que a sincronização classificou.
 */
class DemoUndoFlowTest extends DemoFlowBase {

	@Test
	@Order(1)
	void undoingTheDemoChangeSetSendsTheClassifiedOnesBackToTheQueue() throws InterruptedException {
		awaitOrderNames(2);
		int before = queue("2026-10").size();
		int rules = list(get("/api/rules?limit=200")).size();
		int accounts = list(get("/api/accounts")).size();
		long demo = changeSetOf("DEMO").get("id").asLong();
		// as idas à padaria e à cafeteria trocadas à mão e os nomes que os pedidos do email deram mexem no que a alteração
		// classificou: desfazem-se antes, as mais novas primeiro
		list(get("/api/history?limit=200").get("changeSets")).stream()
			.filter(changeSet -> changeSet.get("summary").asString().startsWith("Correção: Padaria")
					|| changeSet.get("summary").asString().startsWith("Correção: Cafeteria")
					|| changeSet.get("cause").asString().equals("ORDERS"))
			.forEach(changeSet -> post("/api/history/{id}/undo", changeSet.get("id").asLong()));

		long undo = post("/api/history/{id}/undo", demo).get("changeSetId").asLong();

		assertThat(queue("2026-10")).as("sem o cadastro, tudo volta para \"A classificar\"")
			.hasSizeGreaterThan(before + 20);
		assertThat(get("/api/rules").get("total").asInt()).isZero();
		assertThat(list(get("/api/month/{period}", "2026-09").get("spending")))
			.as("sem categorias, o gasto fica todo sem categoria")
			.hasSize(1);

		// refazer restaura contas, favorecidos e regras, na ordem das dependências
		post("/api/history/{id}/undo", undo);

		assertThat(list(get("/api/rules?limit=200"))).hasSize(rules);
		assertThat(list(get("/api/accounts"))).hasSize(accounts);
		// as 3 idas à cafeteria que a demonstração classificou à mão voltaram para a fila e não foram refeitas
		assertThat(queue("2026-10")).hasSize(before + 3);
	}
}
