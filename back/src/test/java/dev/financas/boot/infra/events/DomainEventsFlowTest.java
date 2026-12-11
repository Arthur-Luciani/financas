package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.boot.support.FlowTest;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.history.domain.DomainEvent;

/**
 * O mecanismo de eventos de domínio de ponta a ponta (ADR-0045), com um evento e um listener de teste: o registro de
 * publicações no SQLite, a entrega só depois do commit, a falha e o reenvio, a queda.
 */
@Import(DomainEventsFlowTest.Config.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DomainEventsFlowTest extends FlowTest {

	record TestEvent(String name, long value) implements DomainEvent {
		@Override
		public DomainEvent withAggregateId(long id) {
			return this;
		}
	}

	static class Recorder {

		private final List<TestEvent> received = new CopyOnWriteArrayList<>();

		private final List<String> threads = new CopyOnWriteArrayList<>();

		private volatile RuntimeException failWith;

		private volatile CountDownLatch hold;

		// o bean é um proxy (@Async): o teste lê pelos métodos, nunca pelos campos
		public List<TestEvent> received() {
			return received;
		}

		public List<String> threads() {
			return threads;
		}

		public void failWith(RuntimeException error) {
			this.failWith = error;
		}

		/** O listener que chegar daqui em diante espera o latch (o trabalho "ainda rodando"). */
		public void holdUntil(CountDownLatch latch) {
			this.hold = latch;
		}

		@TransactionalEventListener
		@Async(EventExecutors.CNPJ)
		void on(TestEvent event) {
			threads.add(Thread.currentThread().getName());
			CountDownLatch holding = hold;
			if (holding != null) {
				try {
					holding.await();
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return;
				}
			}
			if (failWith != null) {
				throw failWith;
			}
			received.add(event);
		}
	}

	@TestConfiguration
	static class Config {

		@Bean
		Recorder recorder() {
			return new Recorder();
		}
	}

	@Autowired
	private DomainEventPublisher publisher;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private Recorder recorder;

	@Autowired
	private EventRetry retry;

	private Map<String, Object> publication(String name) {
		return jdbc.sql("SELECT * FROM event_publication WHERE serialized_event LIKE :like ORDER BY publication_date DESC")
			.param("like", "%\"" + name + "\"%")
			.query()
			.listOfRows()
			.stream()
			.findFirst()
			.orElse(null);
	}

	/** Uma data de antes de esta execução subir: a publicação que um Cofre anterior largou (#618). */
	private static Instant beforeThisRun() {
		return Instant.now().minus(Duration.ofDays(1));
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) {
			Thread.sleep(50);
		}
		assertThat(condition.getAsBoolean()).as("condição não chegou a valer").isTrue();
	}

	@Test
	@Order(1)
	void afterTheCommitTheListenerReceivesTheEventOnTheTrabalhoThread() throws InterruptedException {
		tx.executeWithoutResult(status -> publisher.publish(new TestEvent("commit", 7)));

		await(() -> recorder.received().contains(new TestEvent("commit", 7)));
		await(() -> "COMPLETED".equals(publication("commit").get("status")));
		assertThat(recorder.threads()).allSatisfy(name -> assertThat(name).startsWith("eventos-cnpj-"));
		assertThat(publication("commit").get("completion_date")).isNotNull();
	}

	@Test
	@Order(2)
	void aRollbackLeavesNoPublicationAndTheListenerIsNeverCalled() throws InterruptedException {
		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			publisher.publish(new TestEvent("rollback", 1));
			throw new IllegalArgumentException("desfaz");
		})).isInstanceOf(IllegalArgumentException.class);

		Thread.sleep(300);
		assertThat(publication("rollback")).isNull();
		assertThat(recorder.received()).noneMatch(event -> event.name().equals("rollback"));
	}

	@Test
	@Order(3)
	void aFailingListenerLeavesAFailedPublicationThatTheRetryDeliversAgain() throws InterruptedException {
		recorder.failWith(new IllegalStateException("boom"));
		tx.executeWithoutResult(status -> publisher.publish(new TestEvent("falha", 2)));

		await(() -> publication("falha") != null && "FAILED".equals(publication("falha").get("status"))
				&& publication("falha").get("last_error") != null);
		Map<String, Object> failed = publication("falha");
		assertThat(failed.get("last_error")).isEqualTo("boom");
		assertThat(failed.get("item_failures")).isEqualTo(1);
		assertThat(failed.get("source_failures")).isEqualTo(0);
		assertThat(failed.get("next_retry_at")).isNotNull();
		assertThat(recorder.received()).noneMatch(event -> event.name().equals("falha"));

		recorder.failWith(null);
		jdbc.sql("UPDATE event_publication SET next_retry_at = :past WHERE id = :id")
			.param("past", Instant.now().minusSeconds(5).toString())
			.param("id", failed.get("id"))
			.update();
		retry.fire();

		await(() -> recorder.received().contains(new TestEvent("falha", 2)));
		await(() -> "COMPLETED".equals(publication("falha").get("status")));
		assertThat(publication("falha").get("next_retry_at")).isNull();
	}

	@Test
	@Order(4)
	void aPublicationLeftIncompleteByACrashIsDeliveredOnStartup() throws InterruptedException {
		String listener = (String) publication("commit").get("listener_id");
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date, status)
				VALUES (:id, :listener, :type, :json, :at, 'PUBLISHED')
				""")
			.param("id", id.toString())
			.param("listener", listener)
			.param("type", TestEvent.class.getName())
			.param("json", "{\"name\":\"queda\",\"value\":9}")
			.param("at", beforeThisRun().toString())
			.update();

		retry.start();

		await(() -> recorder.received().contains(new TestEvent("queda", 9)));
		await(() -> "COMPLETED".equals(publication("queda").get("status")));
	}

	@Test
	@Order(5)
	void aPublicationLeftResubmittedByACrashIsDeliveredOnStartup() throws InterruptedException {
		String listener = (String) publication("commit").get("listener_id");
		jdbc.sql("""
				INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date, status,
				                               item_failures, last_failure)
				VALUES (:id, :listener, :type, :json, :at, 'RESUBMITTED', 1, 'ITEM')
				""")
			.param("id", UUID.randomUUID().toString())
			.param("listener", listener)
			.param("type", TestEvent.class.getName())
			.param("json", "{\"name\":\"reenvio\",\"value\":11}")
			.param("at", beforeThisRun().minusSeconds(60).toString())
			.update();

		retry.start();
		assertThat(publication("reenvio").get("status")).isEqualTo("FAILED");
		jdbc.sql("UPDATE event_publication SET next_retry_at = :past WHERE id = :id")
			.param("past", Instant.now().minusSeconds(5).toString())
			.param("id", publication("reenvio").get("id"))
			.update();
		retry.fire();

		await(() -> recorder.received().contains(new TestEvent("reenvio", 11)));
		await(() -> "COMPLETED".equals(publication("reenvio").get("status")));
	}

	@Test
	@Order(6)
	void publishingOutsideATransactionIsRefused() {
		assertThatThrownBy(() -> publisher.publish(new TestEvent("solto", 3))).isInstanceOf(IllegalStateException.class)
			.hasMessageStartingWith("Evento publicado fora de uma transação");
	}

	@Test
	@Order(7)
	void aPublicationStillRunningWhenTheStartupSweepsIsNotResentSoTheListenerRunsOnce() throws InterruptedException {
		// o listener desta execução já pegou a publicação e ainda não terminou (a carga da demonstração, os bootstraps)
		CountDownLatch release = new CountDownLatch(1);
		recorder.holdUntil(release);
		int started = recorder.threads().size();
		try {
			tx.executeWithoutResult(status -> publisher.publish(new TestEvent("andamento", 21)));
			await(() -> recorder.threads().size() == started + 1);

			retry.start();

			assertThat(publication("andamento").get("status")).isNotEqualTo("FAILED");
		}
		finally {
			release.countDown();
			recorder.holdUntil(null);
		}
		// a fila do trabalho é uma thread só: o que entra depois só roda depois de tudo o que já estava nela
		tx.executeWithoutResult(status -> publisher.publish(new TestEvent("depois", 22)));
		await(() -> recorder.received().contains(new TestEvent("depois", 22)));
		await(() -> "COMPLETED".equals(publication("andamento").get("status")));

		assertThat(recorder.received().stream().filter(event -> event.name().equals("andamento"))).hasSize(1);
	}
}
