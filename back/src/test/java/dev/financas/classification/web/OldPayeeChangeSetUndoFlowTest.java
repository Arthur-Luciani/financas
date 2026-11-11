package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.JsonNode;

/**
 * A alteração de antes do ADR-0036, que guardou a categoria padrão e o "sou eu" no favorecido, ainda se desfaz: o
 * favorecido volta (apelido e identificadores) e a classificação não muda por ele, porque o desfazer só
 * restaura fotografias.
 */
class OldPayeeChangeSetUndoFlowTest extends ClassificationFlowTest {

	@Autowired
	private JdbcClient jdbc;

	@Test
	void undoingAChangeSetFromBeforeTheRulesRestoresThePayeeAndLeavesTheClassificationAlone() {
		long checking = checking("Banco Antigo");
		long market = category("Mercado Antigo");
		JsonNode tx = pix(checking, "-20.00", "2026-08-03", "Casa Antiga");
		long payee = api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().put(new java.util.HashMap<>(Map.of("nickname", "Casa Nova")), "/api/payees/{id}", payee).ok();
		correct(tx.get("id").asLong(), Map.of("scope", "ONLY_THIS", "accountId", market)).ok();

		String identifiers = "[{\"kind\":\"NAME\",\"value\":\"CASA ANTIGA\"}]";
		String before = "{\"id\":" + payee + ",\"nickname\":\"Casa Antiga\",\"defaultAccountId\":" + market
				+ ",\"self\":true,\"identifiers\":" + identifiers + "}";
		// a fotografia de depois é a que o código grava hoje, com os dois campos de antes acrescentados
		String current = jdbc.sql("SELECT after FROM aggregate_change WHERE aggregate_type = 'payee' AND aggregate_id = :p ORDER BY id DESC LIMIT 1")
			.param("p", payee)
			.query(String.class)
			.single();
		String after = "{\"defaultAccountId\":null,\"self\":false," + current.substring(1);
		long changeSet = jdbc.sql("INSERT INTO change_set (at, cause, summary) VALUES ('2026-08-04T10:00:00Z', 'PAYEES', 'Favorecido: antigo')")
			.update() >= 0
					? jdbc.sql("SELECT max(id) FROM change_set").query(Long.class).single() : 0;
		jdbc.sql("INSERT INTO aggregate_change (change_set_id, aggregate_type, aggregate_id, before, after) VALUES (:b, 'payee', :p, :before, :after)")
			.param("b", changeSet)
			.param("p", payee)
			.param("before", before)
			.param("after", after)
			.update();

		undo(changeSet).ok();

		JsonNode restored = payees().stream().filter(p -> p.get("id").asLong() == payee).findFirst().orElseThrow();
		assertThat(restored.get("nickname").asString()).isEqualTo("Casa Antiga");
		assertThat(restored.get("identifiers").get(0).get("value").asString()).isEqualTo("CASA ANTIGA");
		assertThat(restored.has("self")).isFalse();
		assertThat(counterAccount(transaction(tx.get("id").asLong()))).isEqualTo(market);
	}
}
