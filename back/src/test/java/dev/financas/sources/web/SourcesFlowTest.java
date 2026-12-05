package dev.financas.sources.web;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.boot.support.MutableClock;
import dev.financas.sources.infra.pluggy.FakePluggy;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * Base dos fluxos das Fontes: o app aponta para um {@link FakePluggy} (um por classe), com as
 * credenciais de teste, e o relógio parado em 10/10/2026 (as fixtures são de setembro e outubro).
 */
@Import(SourcesFlowTest.FixedClock.class)
public abstract class SourcesFlowTest extends FlowTest {

	public static final Instant NOW = Instant.parse("2026-10-10T15:00:00Z");

	protected static final FakePluggy PLUGGY = new FakePluggy();

	/** O relógio do app: parado em {@link #NOW}; o teste que o adianta volta a {@code NOW} no fim. */
	protected static final MutableClock CLOCK = new MutableClock(NOW, ZoneId.of("America/Sao_Paulo"));

	@DynamicPropertySource
	static void pluggy(DynamicPropertyRegistry registry) {
		registry.add("cofre.pluggy.base-url", () -> PLUGGY.baseUrl().toString());
		registry.add("cofre.pluggy.client-id", () -> FakePluggy.CLIENT_ID);
		registry.add("cofre.pluggy.client-secret", () -> FakePluggy.CLIENT_SECRET);
	}

	@BeforeAll
	@AfterAll
	static void resetPluggy() {
		PLUGGY.reset();
	}

	@AfterEach
	void resetClock() {
		CLOCK.set(NOW);
	}

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return CLOCK;
		}
	}

	/** Conecta o item das fixtures; devolve o id da conexão. */
	protected long connect() {
		return api().post(Map.of("itemId", PluggyFixtures.ITEM_ID), "/api/connections")
			.ok()
			.get("connection")
			.get("id")
			.asLong();
	}

	protected JsonNode sync(long connectionId) {
		return syncResponse(connectionId).ok();
	}

	protected Response syncResponse(long connectionId) {
		return api().post(null, "/api/connections/{id}/sync", connectionId);
	}

	protected JsonNode connection(long id) {
		return list(api().get("/api/connections").ok()).stream()
			.filter(connection -> connection.get("id").asLong() == id)
			.findFirst()
			.orElseThrow();
	}

	/** A conta do Livro criada para a conta corrente das fixtures. */
	protected long checkingAccount(long connectionId) {
		return list(connection(connectionId).get("accounts")).stream()
			.filter(account -> account.get("externalId").asString().equals(PluggyFixtures.CHECKING_ID))
			.findFirst()
			.orElseThrow()
			.get("accountId")
			.asLong();
	}

	/** A transação do Livro cujo lançamento de fato veio da transação {@code n} das fixtures. */
	protected JsonNode transactionOf(long accountId, int n) {
		String description = PluggyFixtures.transaction(n).get("description").asString().replaceAll("\\s+", " ");
		return transactions(accountId).stream()
			.filter(tx -> list(tx.get("entries")).stream()
				.anyMatch(entry -> description.equals(entry.path("description").asString(null))))
			.findFirst()
			.orElseThrow(() -> new AssertionError("Nenhuma transação com " + description));
	}

	/** O lançamento de fato da transação {@code n} das fixtures. */
	protected JsonNode factOf(long accountId, int n) {
		String description = PluggyFixtures.transaction(n).get("description").asString().replaceAll("\\s+", " ");
		return list(transactionOf(accountId, n).get("entries")).stream()
			.filter(entry -> description.equals(entry.path("description").asString(null)))
			.findFirst()
			.orElseThrow();
	}

	protected List<JsonNode> transactions(long accountId) {
		return list(api().get("/api/transactions?from=2025-01-01&to=2027-12-31&accountId=" + accountId).ok());
	}

	protected long category(String name) {
		return api().post(Map.of("name", name, "type", "CATEGORY", "klass", "EXPENSE"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
	}

	protected BigDecimal balance(long accountId, String date) {
		return api().get("/api/accounts/{id}/balance?date={date}&mode=POSTED", accountId, date)
			.ok()
			.get("balance")
			.decimalValue();
	}

	/**
	 * O Pluggy recria o pendente da fixture 11 efetivado, com outro id, no dia seguinte e com centavos
	 * a mais, e o app sincroniza.
	 */
	protected JsonNode syncWithThePendingPostedUnderAnotherId(long connectionId) {
		ObjectNode posted = PluggyFixtures.transaction(11);
		posted.put("id", "7e000000-0000-4000-8000-000000000012");
		posted.put("status", "POSTED");
		posted.put("amount", new BigDecimal("-20.10"));
		posted.put("date", "2026-10-09T13:00:00.000Z");
		List<ObjectNode> now = new ArrayList<>(fixturesWithout(11));
		now.add(posted);
		PLUGGY.transactions(now);
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:00:00Z"));
		return sync(connectionId);
	}

	/** As transações das fixtures sem as de número {@code ns}. */
	protected static List<ObjectNode> fixturesWithout(int... ns) {
		return PluggyFixtures.transactions().stream().filter(tx -> {
			for (int n : ns) {
				if (tx.get("id").asString().endsWith(String.format("%04d", n))) {
					return false;
				}
			}
			return true;
		}).toList();
	}

	protected static List<JsonNode> list(JsonNode array) {
		return StreamSupport.stream((array.has("items") ? array.get("items") : array).spliterator(), false).toList();
	}
}
