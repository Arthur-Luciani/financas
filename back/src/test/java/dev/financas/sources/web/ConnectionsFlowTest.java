package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.application.sync.SyncResult;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/** As conexões: o estado que o Pluggy informa, os erros da fonte e a verificação periódica. */
class ConnectionsFlowTest extends SourcesFlowTest {

	@Autowired
	private SyncConnectionUseCase syncUseCase;

	@AfterEach
	void backToTheFixtures() {
		PLUGGY.reset();
	}

	@Test
	void anItemWithALoginErrorShowsWhatToDoAndStillReadsWhatThePluggyHas() {
		long connectionId = connect();
		PLUGGY.item(PluggyFixtures.read("item-login-error.json"));

		JsonNode result = sync(connectionId);

		assertThat(result.get("read").asBoolean()).isTrue();
		JsonNode connection = result.get("connection");
		assertThat(connection.get("status").asString()).isEqualTo("LOGIN_ERROR");
		assertThat(connection.get("statusLabel").asString()).isEqualTo("erro de login");
		assertThat(connection.get("statusDetail").asString()).contains("Meu Pluggy");
	}

	@Test
	void whileThePluggyIsUpdatingNothingIsReadEvenWhenAsked() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		int before = transactions(accountId).size();
		ObjectNode updating = PluggyFixtures.item();
		updating.put("status", "UPDATING");
		PLUGGY.item(updating);
		PLUGGY.transactions(fixturesWithout(3, 5, 6));

		Response response = syncResponse(connectionId);

		assertThat(response.status()).isEqualTo(409);
		assertThat(response.body().get("message").asString()).contains("atualizando");
		assertThat(transactions(accountId)).hasSize(before);
		assertThat(transactions(accountId)).noneMatch(tx -> list(tx.get("entries")).stream()
			.anyMatch(entry -> entry.get("status").asString().equals("REMOVED")));
		assertThat(connection(connectionId).get("status").asString()).isEqualTo("UPDATING");
	}

	@Test
	void anAccountIgnoredByTheMapStaysIgnoredEvenIfTheSourceChangesItsKind() {
		long connectionId = connect();
		sync(connectionId);
		java.util.List<ObjectNode> accounts = PluggyFixtures.accounts();
		ObjectNode card = accounts.get(1);
		card.put("type", "BANK").put("subtype", "CHECKING_ACCOUNT");
		PLUGGY.accounts(accounts);

		JsonNode result = sync(connectionId);

		assertThat(result.get("read").asBoolean()).isTrue();
		assertThat(list(connection(connectionId).get("accounts")).get(1).get("accountId").isNull()).isTrue();
	}

	@Test
	void anItemThatThePluggyDoesNotKnowIsAnErrorOfTheSource() {
		long connectionId = api().post(Map.of("itemId", "00000000-0000-4000-8000-000000000999"), "/api/connections")
			.ok()
			.get("connection")
			.get("id")
			.asLong();

		Response response = syncResponse(connectionId);

		assertThat(response.status()).isEqualTo(502);
		assertThat(response.body().get("code").asString()).isEqualTo("SOURCE");
		assertThat(response.body().get("message").asString()).contains("não encontrou o item");
	}

	@Test
	void theItemIdIsRequiredAndAnUnknownConnectionIsNotFound() {
		assertThat(api().post(Map.of("itemId", " "), "/api/connections").status()).isEqualTo(400);
		assertThat(syncResponse(999).status()).isEqualTo(404);
	}

	@Test
	void thePeriodicCheckReadsTheTransactionsOnlyWhenThePluggyUpdated() {
		long connectionId = connect();
		sync(connectionId);
		PLUGGY.reset();

		SyncResult nothingNew = syncUseCase.sync(connectionId, false);

		assertThat(nothingNew.read()).isFalse();
		assertThat(PLUGGY.requests()).noneMatch(request -> request.contains("/transactions"));

		PLUGGY.updatedAt(Instant.parse("2026-10-11T01:30:00Z"));
		SyncResult updated = syncUseCase.sync(connectionId, false);

		assertThat(updated.read()).isTrue();
		assertThat(PLUGGY.requests()).anyMatch(request -> request.contains("/v2/transactions")
				&& request.contains("dateFrom=2026-09-10"));
	}

	@Test
	void theSourceIsStoppedOnlyWhenThePluggyDidNotUpdateForMoreThan36Hours() {
		long connectionId = connect();
		sync(connectionId);
		Instant updatedAt = Instant.parse(connection(connectionId).get("sourceUpdatedAt").asString());

		// lida há pouco: em dia
		CLOCK.set(updatedAt.plus(Connection.STALE_AFTER));
		assertThat(connection(connectionId).get("stoppedForHours").isNull()).isTrue();

		// um minuto além das 36 h: parada, com o tempo
		CLOCK.set(updatedAt.plus(Connection.STALE_AFTER).plusSeconds(60));
		assertThat(connection(connectionId).get("stoppedForHours").asLong()).isEqualTo(36);

		// três dias: o aviso diz quanto
		CLOCK.set(updatedAt.plus(Duration.ofDays(3)));
		assertThat(connection(connectionId).get("stoppedForHours").asLong()).isEqualTo(72);

		// o Meu Pluggy atualizou e o Sincronizar agora leu: volta ao normal
		PLUGGY.updatedAt(CLOCK.instant().minusSeconds(600));
		sync(connectionId);
		assertThat(connection(connectionId).get("stoppedForHours").isNull()).isTrue();
	}

	@Test
	void aManualEntryHasNoSourceRecordsAndAnUnknownEntryIsNotFound() {
		long checking = api().post(Map.of("name", "Carteira", "type", "CASH"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
		JsonNode tx = api().post(Map.of("accountId", checking, "amount", "-10.00", "postedOn", "2026-10-01"),
				"/api/transactions")
			.ok()
			.get("transaction");
		long entryId = tx.get("entries").get(0).get("id").asLong();

		assertThat(list(api().get("/api/entries/{id}/source-records", entryId).ok())).isEmpty();
		assertThat(api().get("/api/entries/{id}/source-records", 999_999).status()).isEqualTo(404);
	}
}
