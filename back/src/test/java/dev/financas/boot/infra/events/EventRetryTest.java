package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.scheduling.TaskScheduler;

import dev.financas.boot.support.MutableClock;
import dev.financas.boot.support.TestDatabase;
import dev.financas.history.application.SourceUnavailableException;

/** As esperas, o limite e o agendamento único do despertador, sem relógio nem thread (ADR-0045). */
class EventRetryTest {

	private static final Instant START = Instant.parse("2026-03-01T10:00:00Z");

	private static final PublicationTargetIdentifier LISTENER = PublicationTargetIdentifier.of("ouvinte");

	private SqliteEventPublicationRepository repository;

	private JdbcClient jdbc;

	private MutableClock clock;

	private TaskScheduler scheduler;

	private final List<Set<UUID>> resubmitted = new ArrayList<>();

	private EventRetry retry;

	@BeforeEach
	void setUp(@TempDir Path dir) {
		jdbc = TestDatabase.copyIn(dir);
		EventSerializer serializer = new EventSerializer() {
			@Override
			public Object serialize(Object event) {
				return TestDatabase.JSON.writeValueAsString(event);
			}

			@Override
			public <T> T deserialize(Object serialized, Class<T> type) {
				return TestDatabase.JSON.readValue((String) serialized, type);
			}
		};
		repository = new SqliteEventPublicationRepository(jdbc, serializer);
		clock = new MutableClock(START, ZoneOffset.UTC);
		scheduler = mock(TaskScheduler.class);
		when(scheduler.schedule(any(Runnable.class), any(Instant.class))).thenAnswer(call -> mock(ScheduledFuture.class));
		retry = newRetry();
	}

	private EventRetry newRetry() {
		return new EventRetry(repository, resubmitted::add, scheduler, clock);
	}

	/**
	 * O Cofre desligou e subiu de novo: o que já estava no registro é de uma execução anterior, e o que for publicado
	 * daqui em diante é desta (o {@link EventRetry} marca o início de cada execução ao nascer).
	 */
	private void restartTheApp() {
		clock.advance(Duration.ofMinutes(1));
		retry = newRetry();
	}

	record Fato(String nome) {
	}

	private UUID publish(String nome) {
		return publish(nome, LISTENER);
	}

	private UUID publish(String nome, PublicationTargetIdentifier listener) {
		return repository.create(TargetEventPublication.of(new Fato(nome), listener, clock.instant())).getIdentifier();
	}

	private Instant nextRetry(UUID id) {
		return jdbc.sql("SELECT next_retry_at FROM event_publication WHERE id = :id AND next_retry_at IS NOT NULL")
			.param("id", id.toString())
			.query(String.class)
			.optional()
			.map(Instant::parse)
			.orElse(null);
	}

	private Instant lastScheduled() {
		ArgumentCaptor<Instant> at = ArgumentCaptor.forClass(Instant.class);
		verify(scheduler, org.mockito.Mockito.atLeastOnce()).schedule(any(Runnable.class), at.capture());
		return at.getValue();
	}

	private void failItem(UUID id) {
		retry.failed(id, new IllegalStateException("erro do item"));
	}

	private void failSource(UUID id) {
		retry.failed(id, new SourceUnavailableException("fonte fora"));
	}

	@Test
	void anItemErrorWaitsOneFiveThirtyMinutesAndTwoHoursThenTheFifthParksIt() {
		UUID id = publish("a");

		List<Duration> waits = new ArrayList<>();
		for (int i = 1; i <= 4; i++) {
			failItem(id);
			waits.add(Duration.between(clock.instant(), nextRetry(id)));
		}
		failItem(id);

		assertThat(waits).containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
				Duration.ofHours(2));
		assertThat(nextRetry(id)).isNull();
		assertThat(jdbc.sql("SELECT item_failures FROM event_publication").query(Integer.class).single()).isEqualTo(5);
		assertThat(jdbc.sql("SELECT last_error FROM event_publication").query(String.class).single())
			.isEqualTo("erro do item");
		assertThat(repository.earliestRetry()).isEmpty();
	}

	@Test
	void aSourceOutageNeverParksThePublication() {
		UUID id = publish("a");

		List<Duration> waits = new ArrayList<>();
		for (int i = 1; i <= 10; i++) {
			failSource(id);
			waits.add(Duration.between(clock.instant(), nextRetry(id)));
		}

		assertThat(waits).startsWith(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
				Duration.ofHours(2), Duration.ofHours(12), Duration.ofHours(12));
		assertThat(waits).endsWith(Duration.ofHours(12));
		assertThat(nextRetry(id)).isNotNull();
		assertThat(jdbc.sql("SELECT source_failures FROM event_publication").query(Integer.class).single()).isEqualTo(10);
	}

	@Test
	void theSourceBeingTheCauseOfTheExceptionCounts() {
		UUID id = publish("a");

		retry.failed(id, new IllegalStateException("embrulho", new SourceUnavailableException("fonte fora")));

		assertThat(jdbc.sql("SELECT source_failures FROM event_publication").query(Integer.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT item_failures FROM event_publication").query(Integer.class).single()).isZero();
	}

	@Test
	void twoFailedPublicationsLeaveASingleWakeUpAtTheEarliestTime() {
		UUID first = publish("a");
		UUID second = publish("b");

		failItem(first);
		clock.advance(Duration.ofMinutes(10));
		failItem(second);

		// a primeira vence em 1 min; a segunda (10 min depois) só em 11 min: o agendamento fica na mais cedo
		assertThat(lastScheduled()).isEqualTo(START.plus(Duration.ofMinutes(1)));
		verify(scheduler, times(1)).schedule(any(Runnable.class), any(Instant.class));
	}

	@Test
	void whenTheWakeUpFiresItResubmitsTheDueOnesAndSchedulesTheNext() {
		UUID first = publish("a");
		UUID second = publish("b");
		failItem(first);
		clock.advance(Duration.ofMinutes(2));
		failItem(second);

		retry.fire();

		// a primeira venceu e foi reenviada (a de teste não passa pelo Modulith: só confere o pedido de reenvio)
		assertThat(resubmitted).containsExactly(Set.of(first));
		assertThat(nextRetry(first)).isNull();
		assertThat(lastScheduled()).isEqualTo(START.plus(Duration.ofMinutes(3)));
	}

	@Test
	void whenTheSourceComesBackThePublicationsOfThatListenerThatWaitedForItAreResubmittedAtOnce() {
		UUID waiting = publish("a");
		UUID other = publish("b", PublicationTargetIdentifier.of("outro"));
		UUID itemError = publish("c");
		UUID worked = publish("d");
		failSource(waiting);
		failSource(other);
		failItem(itemError);

		repository.markCompleted(worked, clock.instant());

		// só a do mesmo ouvinte que esperava a fonte; a de erro do item e a de outro ouvinte seguem esperando
		assertThat(resubmitted).containsExactly(Set.of(waiting));
		assertThat(nextRetry(waiting)).isNull();
		assertThat(nextRetry(other)).isNotNull();
		assertThat(nextRetry(itemError)).isNotNull();
	}

	@Test
	void onStartupTheWaitRestartsFromTheStartupTheUntouchedIsResubmittedAndTheParkedStaysParked() {
		UUID waitingTwoHours = publish("a");
		for (int i = 0; i < 4; i++) {
			failItem(waitingTwoHours);
		}
		UUID untouched = publish("b");
		UUID parked = publish("c");
		for (int i = 0; i < 5; i++) {
			failItem(parked);
		}
		// o app ficou desligado por um dia: o tempo parado não conta
		clock.advance(Duration.ofDays(1));
		restartTheApp();

		retry.start();

		assertThat(nextRetry(waitingTwoHours)).isEqualTo(clock.instant().plus(Duration.ofHours(2)));
		assertThat(resubmitted).containsExactly(Set.of(untouched));
		assertThat(nextRetry(parked)).isNull();
		assertThat(lastScheduled()).isEqualTo(clock.instant().plus(Duration.ofHours(2)));
	}

	@Test
	void onStartupWhatTheCrashLeftOutsideFailedBecomesFailedSoTheRegistryCanResubmitIt() {
		UUID published = publish("a");
		UUID resubmittedBeforeTheCrash = publish("b");
		failItem(resubmittedBeforeTheCrash);
		repository.markResubmitted(resubmittedBeforeTheCrash, clock.instant());
		restartTheApp();

		retry.start();

		assertThat(jdbc.sql("SELECT status FROM event_publication WHERE id = :id").param("id", published.toString())
			.query(String.class).single()).isEqualTo("FAILED");
		assertThat(jdbc.sql("SELECT status FROM event_publication WHERE id = :id")
			.param("id", resubmittedBeforeTheCrash.toString()).query(String.class).single()).isEqualTo("FAILED");
		assertThat(resubmitted).containsExactly(Set.of(published));
	}

	@Test
	void aBusyDatabaseOnStartupDoesNotBringTheAppDownAndTheUntouchedGoOutOnTheNextAttempt() throws Exception {
		UUID untouched = publish("a");
		String file = jdbc.sql("PRAGMA database_list").query().listOfRows().getFirst().get("file").toString();
		ArgumentCaptor<Runnable> again = ArgumentCaptor.forClass(Runnable.class);
		restartTheApp();

		// outro gravador segura o lock além do busy_timeout (#604): a subida não pode cair com SQLITE_BUSY
		try (java.sql.Connection writer = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
				java.sql.Statement st = writer.createStatement()) {
			st.execute("BEGIN IMMEDIATE");
			st.execute("UPDATE event_publication SET status = status");

			assertThatCode(retry::start).doesNotThrowAnyException();
			assertThat(resubmitted).isEmpty();

			verify(scheduler, org.mockito.Mockito.atLeastOnce()).schedule(again.capture(), any(Instant.class));
			assertThat(lastScheduled()).isEqualTo(clock.instant().plus(EventRetry.waitFor(1)));
			st.execute("COMMIT");
		}

		again.getValue().run();

		assertThat(resubmitted).containsExactly(Set.of(untouched));
	}

	@Test
	void aSecondStartupAttemptDoesNotResendWhatTheFirstOneSentNorSweepItWhileItRuns() {
		UUID sent = publish("a");
		restartTheApp();
		retry.start();
		// o listener já pegou a publicação reenviada
		jdbc.sql("UPDATE event_publication SET status = 'PROCESSING' WHERE id = :id").param("id", sent.toString()).update();

		retry.startAgain();

		assertThat(resubmitted).containsExactly(Set.of(sent));
		assertThat(jdbc.sql("SELECT status FROM event_publication WHERE id = :id").param("id", sent.toString())
			.query(String.class).single()).isEqualTo("PROCESSING");
	}

	@Test
	void onStartupWhatThisRunPublishedAndStillRunsIsLeftAloneAndWhatTheLastRunLeftIsStillSwept() {
		UUID leftByTheLastRun = publish("de antes");
		UUID failedBeforeTheCrash = publish("falhou antes");
		failItem(failedBeforeTheCrash);
		restartTheApp();
		UUID published = publish("em andamento");
		UUID processing = publish("rodando");
		jdbc.sql("UPDATE event_publication SET status = 'PROCESSING' WHERE id = :id").param("id", processing.toString()).update();
		UUID failedThisRun = publish("falhou agora");
		failItem(failedThisRun);
		Instant failedAt = nextRetry(failedThisRun);
		clock.advance(Duration.ofSeconds(30));

		retry.start();

		// a desta execução (ainda no listener) não vira FAILED nem é reenviada, e a espera dela não é refeita
		assertThat(status(published)).isEqualTo("PUBLISHED");
		assertThat(status(processing)).isEqualTo("PROCESSING");
		assertThat(nextRetry(failedThisRun)).isEqualTo(failedAt);
		// a largada pela execução anterior continua indo
		assertThat(status(leftByTheLastRun)).isEqualTo("FAILED");
		assertThat(resubmitted).containsExactly(Set.of(leftByTheLastRun));
		assertThat(nextRetry(failedBeforeTheCrash)).isEqualTo(clock.instant().plus(Duration.ofMinutes(1)));
	}

	private String status(UUID id) {
		return jdbc.sql("SELECT status FROM event_publication WHERE id = :id").param("id", id.toString())
			.query(String.class).single();
	}

	/** Outro gravador segura o lock do banco além do {@code busy_timeout} enquanto a ação roda; fechar solta o lock. */
	private void whileTheDatabaseIsLocked(Runnable action) throws Exception {
		String file = jdbc.sql("PRAGMA database_list").query().listOfRows().getFirst().get("file").toString();
		try (java.sql.Connection writer = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
				java.sql.Statement st = writer.createStatement()) {
			st.execute("BEGIN IMMEDIATE");
			st.execute("UPDATE event_publication SET status = status");
			action.run();
		}
	}

	@Test
	void retryNowWithABusyDatabaseDoesNotThrowAndLeavesEverythingAsItWasForTheNextAttempt() throws Exception {
		UUID parked = publish("parada");
		for (int i = 0; i < 5; i++) {
			failItem(parked);
		}
		UUID waiting = publish("esperando");
		failSource(waiting);
		Instant waitingAt = nextRetry(waiting);
		resubmitted.clear();

		whileTheDatabaseIsLocked(
				() -> assertThatCode(() -> assertThat(retry.retryNow()).isZero()).doesNotThrowAnyException());

		assertThat(resubmitted).isEmpty();
		assertThat(repository.retryState(parked).orElseThrow().itemFailures()).isEqualTo(5);
		assertThat(nextRetry(parked)).isNull();
		assertThat(nextRetry(waiting)).isEqualTo(waitingAt);
		// o banco livre: o "tentar de novo" seguinte funciona
		assertThat(retry.retryNow()).isEqualTo(2);
	}

	@Test
	void retryNowWithABusyDatabaseOnTheClearingOfTheWaitingOnesDoesNotThrow() throws Exception {
		UUID waiting = publish("esperando");
		failSource(waiting);
		resubmitted.clear();

		whileTheDatabaseIsLocked(
				() -> assertThatCode(() -> assertThat(retry.retryNow()).isZero()).doesNotThrowAnyException());

		assertThat(resubmitted).isEmpty();
		assertThat(nextRetry(waiting)).isNotNull();
	}

	@Test
	void theSourceBeingBackWithABusyDatabaseDoesNotThrowToWhoTold() throws Exception {
		UUID order = publish("pedido", PublicationTargetIdentifier.of("dev.financas.BuscaDoPedido.on(Gasto)"));
		failSource(order);
		resubmitted.clear();

		whileTheDatabaseIsLocked(
				() -> assertThatCode(() -> retry.sourceIsBackFor("BuscaDoPedido")).doesNotThrowAnyException());

		assertThat(resubmitted).isEmpty();
		assertThat(nextRetry(order)).isNotNull();
	}

	@Test
	void retryNowWhoseResubmissionFailsLeavesTheParkedWithoutFailuresButWithADueTimeSoNoneIsForgotten() {
		UUID parked = publish("parada");
		for (int i = 0; i < 5; i++) {
			failItem(parked);
		}
		EventRetry broken = new EventRetry(repository, ids -> {
			throw new IllegalStateException("fila cheia");
		}, scheduler, clock);

		assertThat(broken.retryNow()).isZero();

		assertThat(repository.retryState(parked).orElseThrow().itemFailures()).isZero();
		assertThat(nextRetry(parked)).isNotNull();
		assertThat(repository.due(clock.instant().plus(EventRetry.waitFor(1)))).extracting(
				SqliteEventPublicationRepository.RetryState::id).contains(parked);
	}

	@Test
	void retryNowResendsTheParkedFromZeroAndTheOnesWaitingForTheSourceKeepingTheirCount() {
		UUID parked = publish("parada");
		for (int i = 0; i < 5; i++) {
			failItem(parked);
		}
		UUID waiting = publish("esperando");
		for (int i = 0; i < 3; i++) {
			failSource(waiting);
		}
		UUID itemError = publish("com tentativas");
		failItem(itemError);
		resubmitted.clear();

		int count = retry.retryNow();

		assertThat(count).isEqualTo(2);
		assertThat(resubmitted).containsExactly(Set.of(parked, waiting));
		assertThat(nextRetry(itemError)).isNotNull();
		assertThat(repository.retryState(parked).orElseThrow().itemFailures()).isZero();
		assertThat(repository.retryState(waiting).orElseThrow().sourceFailures()).isEqualTo(3);

		// a fonte continua fora: a espera seguinte é a da 4ª falha (2 h), não recomeça de 1 min
		failSource(waiting);
		assertThat(nextRetry(waiting)).isEqualTo(clock.instant().plus(Duration.ofHours(2)));
	}

	@Test
	void retryNowLeavesTheOneWhoseLastFailureWasTheItemEvenIfTheSourceFailedBefore() {
		UUID mixed = publish("fonte e depois item");
		failSource(mixed);
		failItem(mixed);
		resubmitted.clear();

		assertThat(retry.retryNow()).isZero();
		assertThat(resubmitted).isEmpty();
		assertThat(nextRetry(mixed)).isNotNull();
	}

	@Test
	void whenTheSourceIsBackForAListenerItsWaitingOnesAreResentAndTheOthersKeepWaiting() {
		UUID order = publish("pedido", PublicationTargetIdentifier.of("dev.financas.BuscaDoPedido.on(Gasto)"));
		failSource(order);
		UUID company = publish("cnpj", PublicationTargetIdentifier.of("dev.financas.ConsultaCnpj.on(Documento)"));
		failSource(company);
		resubmitted.clear();

		retry.sourceIsBackFor("BuscaDoPedido");

		assertThat(resubmitted).containsExactly(Set.of(order));
		assertThat(nextRetry(company)).isNotNull();
	}

	@Test
	void theCompletedOlderThanThirtyDaysAreDeletedWhenItFires() {
		UUID old = publish("velha");
		repository.markCompleted(old, START);
		clock.advance(Duration.ofDays(31));

		retry.fire();

		assertThat(new HashSet<>(jdbc.sql("SELECT id FROM event_publication").query(String.class).list())).isEmpty();
	}
}
