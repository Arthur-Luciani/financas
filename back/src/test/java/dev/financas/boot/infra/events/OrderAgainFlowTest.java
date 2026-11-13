package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.classification.infra.order.FakeMailbox;
import dev.financas.classification.infra.order.FakeOllama;

/**
 * O "buscar de novo" e a seção "Em segundo plano" (ADR-0045, #421 etapa 4). Caixa e modelo falsos; nunca o Gmail nem o
 * Ollama de verdade.
 */
@Import(OrderEventFlowTest.FakeConfig.class)
@TestPropertySource(properties = "cofre.email.enabled=true")
class OrderAgainFlowTest extends FlowTest {

	private static final String SENDER = "Loja <pedidos@loja.example>";

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	FakeOllama ollama;

	@Autowired
	OrderEventFlowTest.FakeSettings settings;

	@Autowired
	JdbcClient jdbc;

	private static long checking;

	@AfterEach
	void restore() {
		settings.since = LocalDate.parse("2000-01-01");
		settings.configured = true;
		mailbox.failing = false;
		ollama.down = false;
	}

	private long account(Map<String, Object> body) {
		return api().post(body, "/api/accounts").ok().get("account").get("id").asLong();
	}

	private long expense(String amount, String date, String payee) {
		if (checking == 0) {
			checking = account(Map.of("name", "Conta Buscar Novo", "type", "CHECKING"));
		}
		Map<String, Object> body = new HashMap<>();
		body.put("accountId", checking);
		body.put("amount", amount);
		body.put("postedOn", date);
		body.put("channel", "PIX");
		body.put("description", "PIX ENVIADO");
		body.put("counterparty", Map.of("name", payee, "personType", "COMPANY"));
		return api().post(body, "/api/transactions").ok().get("transaction").get("id").asLong();
	}

	private String name(long id) {
		return api().get("/api/transactions/{id}/resolution", id).ok().get("name").asString();
	}

	private String status(long id) {
		return api().get("/api/orders/{id}", id).ok().get("status").asString();
	}

	/** A busca terminou com resultado guardado (achou, nada ou ambíguo). */
	private boolean searched(long id) {
		Response response = api().get("/api/orders/{id}", id);
		return response.status() == 200
				&& List.of("FOUND", "NOTHING", "AMBIGUOUS").contains(response.body().get("status").asString());
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 300 && !condition.getAsBoolean(); i++) {
			Thread.sleep(50);
		}
		assertThat(condition.getAsBoolean()).as("condição não chegou a valer").isTrue();
	}

	private JsonNode failureOf(long id) {
		for (JsonNode failure : api().get("/api/background").ok().get("failures")) {
			if (failure.get("subject").asString().startsWith("Transação " + id + ",")) {
				return failure;
			}
		}
		return null;
	}

	@Test
	void searchingAgainFindsTheOrderThatArrivedLateAndNamesTheTransaction() throws InterruptedException {
		long id = expense("-42.90", "2026-09-30", "Loja Buscar Novo Um");
		await(() -> searched(id));
		assertThat(status(id)).isEqualTo("NOTHING");
		assertThat(api().get("/api/orders/{id}", id).ok().get("configured").asBoolean()).isTrue();

		mailbox.add(SENDER, "Seu pedido", "2026-09-30", "<again1@loja.example>", "Você comprou: Fone Novo Busca\nTotal R$ 42,90");
		ollama.when("Você comprou: Fone Novo Busca", true, "Fone Novo Busca");
		Response again = api().post(Map.of(), "/api/orders/{id}/search", id);

		assertThat(again.status()).isEqualTo(200);
		assertThat(again.body().get("status").asString()).isEqualTo("FOUND");
		assertThat(again.body().get("name").asString()).isEqualTo("Fone Novo Busca");
		await(() -> "Fone Novo Busca".equals(name(id)));
	}

	@Test
	void searchingAgainWithTheMailboxDownAnswers503WithTheReasonAndKeepsTheResult() throws InterruptedException {
		long id = expense("-13.13", "2026-09-29", "Loja Buscar Novo Dois");
		await(() -> searched(id));
		mailbox.failing = true;

		Response again = api().post(Map.of(), "/api/orders/{id}/search", id);

		assertThat(again.status()).isEqualTo(503);
		assertThat(again.body().get("message").asString()).contains("não respondeu");
		assertThat(status(id)).isEqualTo("NOTHING");
	}

	@Test
	void searchingAgainRefusesWhatAlreadyFoundAndWhatIsNotAnExpense() throws InterruptedException {
		mailbox.add(SENDER, "Seu pedido", "2026-09-28", "<again3@loja.example>", "Você comprou: Cabo Busca Tres\nTotal R$ 21,21");
		ollama.when("Você comprou: Cabo Busca Tres", true, "Cabo Busca Tres");
		long found = expense("-21.21", "2026-09-28", "Loja Buscar Novo Tres");
		await(() -> searched(found) && "FOUND".equals(status(found)));

		assertThat(api().post(Map.of(), "/api/orders/{id}/search", found).status()).isEqualTo(409);

		long income = expense("31.31", "2026-09-27", "Cliente Buscar Novo");
		assertThat(api().post(Map.of(), "/api/orders/{id}/search", income).status()).isEqualTo(422);
		assertThat(api().post(Map.of(), "/api/orders/{id}/search", 999_999).status()).isEqualTo(404);
		assertThat(api().get("/api/orders/{id}", income).status()).isEqualTo(404);
	}

	@Test
	void anExpenseWhoseSearchWaitsForTheOllamaSaysSoAndSearchingNowFindsTheOrder() throws InterruptedException {
		ollama.down = true;
		mailbox.add(SENDER, "Seu pedido", "2026-09-26", "<again5@loja.example>", "Você comprou: Mouse Busca Cinco\nTotal R$ 55,55");
		ollama.when("Você comprou: Mouse Busca Cinco", true, "Mouse Busca Cinco");
		long id = expense("-55.55", "2026-09-26", "Loja Buscar Novo Cinco");
		await(() -> failureOf(id) != null);

		JsonNode waiting = api().get("/api/orders/{id}", id).ok();
		assertThat(waiting.get("status").asString()).isEqualTo("WAITING");
		assertThat(waiting.get("reason").asString()).contains("o Ollama não está no ar");
		assertThat(waiting.get("configured").asBoolean()).isTrue();
		assertThat(waiting.get("searchedAt").isNull()).isTrue();

		ollama.down = false;
		Response now = api().post(Map.of(), "/api/orders/{id}/search", id);

		assertThat(now.status()).isEqualTo(200);
		assertThat(now.body().get("status").asString()).isEqualTo("FOUND");
		await(() -> "Mouse Busca Cinco".equals(name(id)));
		// a busca deu certo: a publicação que esperava é reenviada na hora e sai de "Em segundo plano"
		await(() -> failureOf(id) == null);
	}

	@Test
	void aConfiguredExpenseWithoutResultAndNothingWaitingIsNotSearchedYet() throws InterruptedException {
		long id = expense("-99.19", "2026-09-22", "Loja Buscar Novo Nove");
		await(() -> searched(id));
		// como se a busca ainda não tivesse rodado
		jdbc.sql("DELETE FROM order_search WHERE transaction_id = :id").param("id", id).update();

		JsonNode notSearched = api().get("/api/orders/{id}", id).ok();
		assertThat(notSearched.get("status").asString()).isEqualTo("NOT_SEARCHED");
		assertThat(notSearched.get("configured").asBoolean()).isTrue();
		assertThat(notSearched.get("searchedAt").isNull()).isTrue();
	}

	@Test
	void anExpenseNotSearchedYetSaysSoAndWhatWillNeverBeSearchedAnswers404() {
		settings.configured = false;
		long unconfigured = expense("-66.66", "2026-09-25", "Loja Buscar Novo Seis");

		JsonNode notSearched = api().get("/api/orders/{id}", unconfigured).ok();
		assertThat(notSearched.get("status").asString()).isEqualTo("NOT_SEARCHED");
		assertThat(notSearched.get("configured").asBoolean()).isFalse();
		assertThat(notSearched.get("reason").isNull()).isTrue();

		settings.configured = true;
		settings.since = LocalDate.parse("2026-10-01");
		long beforeSince = expense("-77.77", "2026-09-24", "Loja Buscar Novo Sete");
		assertThat(api().get("/api/orders/{id}", beforeSince).status()).isEqualTo(404);
		assertThat(api().get("/api/orders/{id}", 999_999).status()).isEqualTo(404);
	}

	@Test
	void retryResendsAtOnceTheSearchWaitingForTheSource() throws InterruptedException {
		mailbox.failing = true;
		long id = expense("-88.88", "2026-09-23", "Loja Buscar Novo Oito");
		await(() -> failureOf(id) != null);
		assertThat(failureOf(id).get("state").asString()).isEqualTo("WAITING_SOURCE");

		mailbox.failing = false;
		mailbox.add(SENDER, "Seu pedido", "2026-09-23", "<again8@loja.example>", "Seu pedido: Caneca Busca Oito\nTotal R$ 88,88");
		ollama.when("Seu pedido: Caneca Busca Oito", true, "Caneca Busca Oito");
		Response retry = api().post(Map.of(), "/api/background/retry");

		assertThat(retry.ok().get("resubmitted").asInt()).isGreaterThanOrEqualTo(1);
		await(() -> failureOf(id) == null);
		await(() -> "Caneca Busca Oito".equals(name(id)));
	}

	@Test
	void theBackgroundListShowsTheWaitingAndTheParkedAndRetryResendsTheParkedOne() throws InterruptedException {
		mailbox.failing = true;
		long id = expense("-64.30", "2026-09-05", "Loja Buscar Novo Quatro");
		await(() -> failureOf(id) != null);

		JsonNode waiting = failureOf(id);
		assertThat(waiting.get("work").asString()).isEqualTo("Busca do pedido");
		assertThat(waiting.get("state").asString()).isEqualTo("WAITING_SOURCE");
		assertThat(waiting.get("source").asString()).isEqualTo("Gmail ou Ollama");
		assertThat(waiting.get("error").asString()).contains("não respondeu");
		assertThat(waiting.get("subject").asString()).contains("05/09/2026").contains("64,30");
		assertThat(waiting.get("attempts").asInt()).isEqualTo(1);
		assertThat(waiting.get("nextRetryAt").isNull()).isFalse();

		jdbc.sql("UPDATE event_publication SET last_failure = 'ITEM', source_failures = 0, item_failures = 5, "
				+ "next_retry_at = NULL WHERE id = :id").param("id", waiting.get("id").asString()).update();
		JsonNode parked = failureOf(id);
		assertThat(parked.get("state").asString()).isEqualTo("PARKED");
		assertThat(parked.get("nextRetryAt").isNull()).isTrue();

		mailbox.failing = false;
		mailbox.add(SENDER, "Seu pedido", "2026-09-05", "<again4@loja.example>", "Seu pedido: Livro Busca Quatro\nTotal R$ 64,30");
		ollama.when("Seu pedido: Livro Busca Quatro", true, "Livro Busca Quatro");
		Response retry = api().post(Map.of(), "/api/background/retry");

		assertThat(retry.ok().get("resubmitted").asInt()).isGreaterThanOrEqualTo(1);
		await(() -> failureOf(id) == null);
		await(() -> "Livro Busca Quatro".equals(name(id)));
	}
}
