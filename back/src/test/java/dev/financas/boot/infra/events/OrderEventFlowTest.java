package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.FlowTest;
import dev.financas.classification.application.order.EmailSettingsStore;
import dev.financas.classification.application.order.EmailSettingsUseCase;
import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.classification.infra.order.FakeMailbox;
import dev.financas.classification.infra.order.FakeOllama;
import dev.financas.classification.infra.order.PendingOrdersRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;

/**
 * Os pedidos do email por evento (ADR-0045, #421 etapa 3): o gasto publica {@code ExpenseRecorded}, o "achou" publica
 * {@code OrderFound}, o "desde" que recua publica {@code EmailSinceMovedBack}. Caixa e modelo falsos; nunca o Gmail nem
 * o Ollama de verdade.
 */
@Import(OrderEventFlowTest.FakeConfig.class)
@TestPropertySource(properties = "cofre.email.enabled=true")
class OrderEventFlowTest extends FlowTest {

	/** A configuração falsa: o "desde" e se o email está configurado mudam de um teste para outro. */
	static final class FakeSettings implements OrderSettings, EmailSettingsStore {

		volatile LocalDate since = LocalDate.parse("2000-01-01");

		volatile boolean configured = true;

		@Override
		public Optional<Search> current() {
			return configured ? Optional.of(new Search(since, List.of("banco.example"))) : Optional.empty();
		}

		@Override
		public State state() {
			return new State("", false, since.toString(), "", "", "", "");
		}

		@Override
		public void save(Update update) {
			configured = true;
			if (update.since() != null && !update.since().isBlank()) {
				since = LocalDate.parse(update.since());
			}
		}
	}

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeMailbox fakeMailbox() {
			return new FakeMailbox();
		}

		@Bean
		@Primary
		FakeOllama fakeOllama() {
			return new FakeOllama();
		}

		@Bean
		@Primary
		FakeSettings fakeSettings() {
			return new FakeSettings();
		}
	}

	private static final String SENDER = "Loja <pedidos@loja.example>";

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	FakeOllama ollama;

	@Autowired
	FakeSettings settings;

	@Autowired
	OrderSearchRepository results;

	@Autowired
	EmailSettingsUseCase emailSettings;

	@Autowired
	PendingOrdersRepository pendingOrders;

	/** O repositório de verdade, espiado: nenhuma busca pode varrer o livro (ADR-0045). */
	@MockitoSpyBean(name = "jdbcTransactionRepository")
	TransactionRepository ledger;

	@Autowired
	EventRetry retry;

	@Autowired
	JdbcClient jdbc;

	private static long checking;

	private static long category;

	private static long savings;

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

	private long checking() {
		if (checking == 0) {
			checking = account(Map.of("name", "Conta Pedidos Evento", "type", "CHECKING"));
			category = account(Map.of("name", "Compras Evento", "type", "CATEGORY", "klass", "EXPENSE"));
			savings = account(Map.of("name", "Reserva Evento", "type", "SAVINGS"));
		}
		return checking;
	}

	private long expense(String amount, String date, String payee) {
		Map<String, Object> body = new HashMap<>();
		body.put("accountId", checking());
		body.put("amount", amount);
		body.put("postedOn", date);
		body.put("channel", "PIX");
		body.put("description", "PIX ENVIADO");
		body.put("counterparty", Map.of("name", payee, "personType", "COMPANY"));
		return api().post(body, "/api/transactions").ok().get("transaction").get("id").asLong();
	}

	private void classifyAs(long id, long account) {
		api().post(Map.of("scope", "ONLY_THIS", "accountId", account), "/api/review/{id}", id).ok();
	}

	private String name(long id) {
		return api().get("/api/transactions/{id}/resolution", id).ok().get("name").asString();
	}

	private boolean searched(long id) {
		return results.findByTransactionId(id).isPresent();
	}

	private int events(String type, long id) {
		return jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE event_type LIKE :type AND serialized_event LIKE :id")
			.param("type", "%" + type)
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(Integer.class)
			.single();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 300 && !condition.getAsBoolean(); i++) {
			Thread.sleep(50);
		}
		assertThat(condition.getAsBoolean()).as("condição não chegou a valer").isTrue();
	}

	private void order(String date, String messageId, String text, String... items) {
		mailbox.add(SENDER, "Seu pedido", date, messageId, text);
		ollama.when(text.lines().findFirst().orElseThrow(), true, items);
	}

	@Test
	void anExpenseIsSearchedAndNamedAfterTheCommitInAChangeSetThatUndoes() throws InterruptedException {
		order("2026-09-30", "<ev1@loja.example>", "Você comprou: Fone de ouvido com fio\nTotal R$ 42,90",
				"Fone de ouvido com fio");

		long id = expense("-42.90", "2026-09-30", "Loja Evento Um");

		await(() -> "Fone de ouvido com fio".equals(name(id)));
		assertThat(events("ExpenseRecorded", id)).isEqualTo(1);
		assertThat(events("OrderFound", id)).isEqualTo(1);
		JsonNode changeSet = api().get("/api/history?limit=1").ok().get("changeSets").get(0);
		assertThat(changeSet.get("cause").asString()).isEqualTo("ORDERS");

		String before = "Loja Evento Um";
		api().post(Map.of(), "/api/history/{id}/undo", changeSet.get("id").asLong()).ok();
		Thread.sleep(300);
		assertThat(name(id)).isNotEqualTo("Fone de ouvido com fio").isEqualTo(before);
	}

	@Test
	void threeExpensesPublishThreeSearches() throws InterruptedException {
		int before = mailbox.searches.get();

		long first = expense("-11.11", "2026-09-01", "Loja Tres A");
		long second = expense("-22.22", "2026-09-01", "Loja Tres B");
		long third = expense("-33.33", "2026-09-01", "Loja Tres C");
		// a alteração que grava o gasto pode ler tudo (a classificação); a busca, que vem depois do commit, não
		clearInvocations(ledger);

		await(() -> searched(first) && searched(second) && searched(third));
		assertThat(mockingDetails(ledger).isSpy()).isTrue();
		verify(ledger, never()).findAll();
		assertThat(mailbox.searches.get() - before).isEqualTo(3);
		assertThat(events("ExpenseRecorded", first) + events("ExpenseRecorded", second) + events("ExpenseRecorded", third))
			.isEqualTo(3);
	}

	@Test
	void anOrderClaimedByACloserExpenseLeavesTheFirstOneAmbiguous() throws InterruptedException {
		order("2026-09-30", "<ev-disputa@loja.example>", "Você comprou: Garrafa térmica\nTotal R$ 57,30",
				"Garrafa térmica");

		long first = expense("-57.30", "2026-09-29", "Loja Disputa A");
		await(() -> results.findByTransactionId(first)
			.map(found -> found.outcome() instanceof SearchOutcome.Found)
			.orElse(false));
		long closer = expense("-57.30", "2026-09-30", "Loja Disputa B");

		// a mais próxima do email fica com o pedido, e a primeira, relida na gravação dela, vira ambígua
		await(() -> results.findByTransactionId(closer)
			.map(found -> found.outcome() instanceof SearchOutcome.Found)
			.orElse(false));
		assertThat(results.findByTransactionId(first).orElseThrow().outcome()).isInstanceOf(SearchOutcome.Ambiguous.class);
	}

	@Test
	void aTransferCorrectedToAnExpenseIsSearched() throws InterruptedException {
		settings.since = LocalDate.parse("2030-01-01");
		long id = expense("-55.50", "2026-09-03", "Loja Transferência");
		classifyAs(id, savings);
		settings.since = LocalDate.parse("2000-01-01");
		Thread.sleep(300);
		assertThat(searched(id)).isFalse();

		classifyAs(id, category);

		await(() -> searched(id));
		assertThat(events("ExpenseRecorded", id)).isGreaterThanOrEqualTo(1);
	}

	@Test
	void aMailboxThatIsDownKeepsThePublicationWaitingAndTheRetryFindsTheOrderAndNamesIt() throws InterruptedException {
		order("2026-09-05", "<ev2@loja.example>", "Seu pedido: Livro Exemplo Evento\nTotal R$ 64,30", "Livro Exemplo Evento");
		mailbox.failing = true;

		long id = expense("-64.30", "2026-09-05", "Loja Evento Gmail");

		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE serialized_event LIKE :id AND source_failures = 1")
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(Integer.class)
			.single() == 1);
		assertThat(searched(id)).isFalse();
		assertThat(jdbc.sql("SELECT last_error FROM event_publication WHERE serialized_event LIKE :id")
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(String.class)
			.single()).contains("não respondeu");
		assertThat(jdbc.sql("SELECT item_failures FROM event_publication WHERE serialized_event LIKE :id")
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(Integer.class)
			.single()).isZero();

		mailbox.failing = false;
		jdbc.sql("UPDATE event_publication SET next_retry_at = :past WHERE serialized_event LIKE :id")
			.param("past", Instant.now().minusSeconds(5).toString())
			.param("id", "%\"transactionId\":" + id + ",%")
			.update();
		retry.fire();

		await(() -> "Livro Exemplo Evento".equals(name(id)));
	}

	@Test
	void anOllamaThatIsDownKeepsThePublicationWaiting() throws InterruptedException {
		order("2026-09-06", "<ev3@loja.example>", "Seu pedido: Mouse Exemplo Evento\nTotal R$ 77,70", "Mouse Exemplo Evento");
		ollama.down = true;

		long id = expense("-77.70", "2026-09-06", "Loja Evento Ollama");

		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE serialized_event LIKE :id AND source_failures = 1")
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(Integer.class)
			.single() == 1);
		assertThat(searched(id)).isFalse();
	}

	@Test
	void anOllamaThatComesBackResumesTheWaitingSearchAtOnceWithoutWaitingForTheRetry() throws InterruptedException {
		order("2026-09-08", "<ev9@loja.example>", "Seu pedido: Cabo Exemplo Retorno\nTotal R$ 55,50", "Cabo Exemplo Retorno");
		ollama.down = true;
		api().post(Map.of("installed", true, "launching", false), "/api/orders/ollama/tray").ok();
		long id = expense("-55.50", "2026-09-08", "Loja Evento Volta");
		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE serialized_event LIKE :id AND source_failures = 1")
			.param("id", "%\"transactionId\":" + id + ",%")
			.query(Integer.class)
			.single() == 1);
		assertThat(searched(id)).isFalse();

		ollama.down = false;
		JsonNode answer = api().post(Map.of("installed", true, "launching", false), "/api/orders/ollama/tray").ok();

		assertThat(answer.get("running").asBoolean()).isTrue();
		await(() -> "Cabo Exemplo Retorno".equals(name(id)));
	}

	@Test
	void movingTheSinceBackSearchesThePeriodThatWasLeftOutAndNothingElse() throws InterruptedException {
		settings.since = LocalDate.parse("2026-09-15");
		order("2026-09-01", "<ev4@loja.example>", "Seu pedido: Teclado Exemplo Evento\nTotal R$ 88,80", "Teclado Exemplo Evento");
		long before = expense("-88.80", "2026-09-01", "Loja Evento Desde Antes");
		long after = expense("-12.34", "2026-09-20", "Loja Evento Desde Depois");
		await(() -> searched(after));
		assertThat(searched(before)).isFalse();
		String searchedAt = jdbc.sql("SELECT searched_at FROM order_search WHERE transaction_id = :id")
			.param("id", after)
			.query(String.class)
			.single();

		emailSettings.save(new EmailSettingsStore.Update(null, null, "2026-08-25", null, null, null));

		await(() -> "Teclado Exemplo Evento".equals(name(before)));
		assertThat(jdbc.sql("SELECT searched_at FROM order_search WHERE transaction_id = :id")
			.param("id", after)
			.query(String.class)
			.single()).isEqualTo(searchedAt);
	}

	@Test
	void movingTheSinceForwardPublishesNothing() throws InterruptedException {
		settings.since = LocalDate.parse("2026-09-15");
		int events = jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE event_type LIKE '%EmailSinceMovedBack'")
			.query(Integer.class)
			.single();

		emailSettings.save(new EmailSettingsStore.Update(null, null, "2026-09-20", null, null, null));

		Thread.sleep(200);
		assertThat(jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE event_type LIKE '%EmailSinceMovedBack'")
			.query(Integer.class)
			.single()).isEqualTo(events);
	}

	@Test
	void configuringTheEmailForTheFirstTimeSearchesTheExpensesSinceTheDate() throws InterruptedException {
		settings.configured = false;
		order("2026-09-08", "<ev5@loja.example>", "Seu pedido: Monitor Exemplo Evento\nTotal R$ 99,90", "Monitor Exemplo Evento");
		long id = expense("-99.90", "2026-09-08", "Loja Evento Primeira Vez");
		Thread.sleep(300);
		assertThat(searched(id)).isFalse();

		emailSettings.save(new EmailSettingsStore.Update("eu@exemplo.test", "senha", "2026-09-01", null, null, null));

		await(() -> "Monitor Exemplo Evento".equals(name(id)));
	}

	@Test
	void theOneTimeTaskPublishesTheNeverSearchedExpensesAndDoesNotRunAgain() throws InterruptedException {
		settings.since = LocalDate.parse("2030-01-01");
		long id = expense("-45.45", "2026-09-09", "Loja Evento Tarefa");
		Thread.sleep(300);
		assertThat(searched(id)).isFalse();
		settings.since = LocalDate.parse("2000-01-01");
		jdbc.sql("DELETE FROM one_time_task WHERE name = 'pedidos-pendentes'").update();

		assertThat(pendingOrders.publishOnce()).isGreaterThanOrEqualTo(1);

		await(() -> searched(id));
		assertThat(pendingOrders.publishOnce()).isZero();
	}
}
