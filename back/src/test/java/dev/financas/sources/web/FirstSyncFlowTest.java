package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * A primeira sincronização (critério de pronto da R4): cria a conta do Livro, o saldo de abertura e
 * as transações pendentes de classificação, e a classificação (R3) classifica o que sabe ao fim do
 * alteração. Sincronizar de novo sem novidade não muda nada.
 */
class FirstSyncFlowTest extends SourcesFlowTest {

	@Test
	void theFirstSyncBringsTheCheckingAccountItsOpeningBalanceAndThePendingTransactions() {
		assertThat(list(api().get("/api/connections").ok())).isEmpty();
		long connectionId = connect();
		assertThat(connect()).as("conectar de novo é a mesma conexão").isEqualTo(connectionId);
		JsonNode nova = connection(connectionId);
		assertThat(nova.get("status").asString()).isEqualTo("NEW");
		assertThat(nova.get("credentials").asString()).isEqualTo("CONFIGURED");

		JsonNode result = sync(connectionId);

		assertThat(result.get("read").asBoolean()).isTrue();
		assertThat(result.get("created").asInt()).isEqualTo(11);
		assertThat(result.get("revised").asInt()).isZero();
		assertThat(result.get("removed").asInt()).isZero();
		assertThat(result.get("changeSetId").isNull()).isFalse();
		JsonNode anchor = result.get("anchors").get(0);
		assertThat(anchor.get("date").asString()).as("o fim do dia anterior ao retrato").isEqualTo("2026-10-08");
		assertThat(anchor.get("balance").decimalValue()).isEqualByComparingTo("5234.56");
		assertThat(anchor.get("matches").asBoolean()).isTrue();

		JsonNode connection = connection(connectionId);
		assertThat(connection.get("status").asString()).isEqualTo("OK");
		assertThat(connection.get("lastSyncAt").asString()).isEqualTo("2026-10-10T15:00:00Z");
		assertThat(connection.get("sourceUpdatedAt").asString()).isEqualTo("2026-10-10T01:35:28.280Z");
		List<JsonNode> links = list(connection.get("accounts"));
		assertThat(links).extracting(link -> link.get("kind").asString()).containsExactly("CHECKING", "CREDIT_CARD");
		assertThat(links.get(1).get("accountId").isNull()).as("o cartão fica de fora").isTrue();

		long accountId = checkingAccount(connectionId);
		JsonNode account = list(api().get("/api/accounts").ok()).stream()
			.filter(a -> a.get("id").asLong() == accountId)
			.findFirst()
			.orElseThrow();
		assertThat(account.get("name").asString()).isEqualTo("Banco Santander");
		assertThat(account.get("type").asString()).isEqualTo("CHECKING");
		assertThat(account.get("identification").asString()).isEqualTo("01000123456-7");

		// o saldo bate com o do banco: a abertura completa o que os 12 meses não explicam
		assertThat(balance(accountId, "2026-10-08")).isEqualByComparingTo("5234.56");
		assertThat(transactions(accountId)).filteredOn(tx -> counterSystem(tx).equals("OPENING_BALANCE")).hasSize(1);

		// a classificação da R3, ao fim da alteração
		assertThat(counterSystem(transactionOf(accountId, 1))).as("rendimento").isEqualTo("YIELD");
		assertThat(counterSystem(transactionOf(accountId, 2))).as("salário").isEqualTo("INCOME");
		assertThat(counterSystem(transactionOf(accountId, 7))).as("Pix recebido").isEqualTo("INCOME");
		assertThat(transactionOf(accountId, 9).get("id").asLong()).as("o Pix devolvido junta com a saída")
			.isEqualTo(transactionOf(accountId, 8).get("id").asLong());
		assertThat(transactionOf(accountId, 3).get("pending").asBoolean()).isTrue();
		assertThat(factOf(accountId, 11).get("status").asString()).isEqualTo("PENDING");
		assertThat(factOf(accountId, 6).get("counterparty").get("document").asString()).isEqualTo("22333444000105");
		assertThat(list(api().get("/api/review?month=2026-09").ok().get("pending"))).isNotEmpty();

		// como veio do banco
		long factId = factOf(accountId, 6).get("id").asLong();
		List<JsonNode> records = list(api().get("/api/entries/{id}/source-records", factId).ok());
		assertThat(records).hasSize(1);
		assertThat(records.getFirst().get("kind").asString()).isEqualTo("TRANSACTION");
		assertThat(records.getFirst().get("payload").get("id").asString())
			.isEqualTo(PluggyFixtures.transaction(6).get("id").asString());

		// a sincronização é fato: fica no histórico e não se desfaz
		long changeSetId = result.get("changeSetId").asLong();
		JsonNode changeSet = list(api().get("/api/history").ok().get("changeSets")).stream()
			.filter(b -> b.get("id").asLong() == changeSetId)
			.findFirst()
			.orElseThrow();
		assertThat(changeSet.get("cause").asString()).isEqualTo("SYNC");
		assertThat(changeSet.get("undoable").asBoolean()).isFalse();
		assertThat(api().post(null, "/api/history/{id}/undo", changeSetId).status()).isEqualTo(409);

		// de novo, sem novidade: nada muda (idempotente)
		int before = transactions(accountId).size();
		JsonNode again = sync(connectionId);
		assertThat(again.get("created").asInt()).isZero();
		assertThat(again.get("revised").asInt()).isZero();
		assertThat(again.get("removed").asInt()).isZero();
		assertThat(again.get("changeSetId").isNull()).isTrue();
		assertThat(again.get("anchors").get(0).get("matches").asBoolean()).isTrue();
		assertThat(transactions(accountId)).hasSize(before);
		assertThat(list(api().get("/api/entries/{id}/source-records", factId).ok())).hasSize(1);
	}

	/** O código de sistema da contrapartida ("" se não é de sistema ou se há mais de uma). */
	private static String counterSystem(JsonNode transaction) {
		List<JsonNode> counters = list(transaction.get("entries")).stream()
			.filter(entry -> entry.get("role").asString().equals("COUNTER"))
			.toList();
		return counters.size() == 1 ? counters.getFirst().path("accountSystem").asString("") : "";
	}
}
