package dev.financas.boot.infra.events;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import dev.financas.boot.infra.events.SqliteEventPublicationRepository.RetryState;
import dev.financas.history.application.SourceUnavailableException;

/**
 * O despertador das publicações que falharam (ADR-0045). Classifica a falha pela exceção do listener: a de
 * {@link SourceUnavailableException} (ou com ela como causa) é <b>fonte fora</b> e nunca para a publicação; qualquer
 * outra é <b>erro do item</b> e, na 5ª falha, deixa a publicação parada (só volta pelo "tentar de novo"). A espera é
 * 1 min, 5 min, 30 min, 2 h e depois 12 h, pela contagem do tipo.
 *
 * Mantém <b>um</b> agendamento pendente, na hora marcada mais cedo; ao disparar, reenvia as vencidas e reagenda. Quando
 * uma publicação de um listener dá certo, as desse listener que esperavam a fonte são reenviadas na hora. Na subida, a
 * espera da vez recomeça contada da subida (o tempo com o app desligado não conta) e a publicação que nunca chegou a ser
 * tratada é entregue na hora. "Largada" é a publicada antes de esta execução nascer: a publicada depois é desta, e o
 * listener dela pode estar rodando (a carga da demonstração, os bootstraps), então nem vira falha nem é reenviada (#618).
 * Nenhum caminho de reenvio deixa o {@code SQLITE_BUSY} subir a quem chamou: a publicação fica como estava ou ganha nova
 * hora, e o reenvio recomeça sozinho.
 */
@Component
class EventRetry {

	private static final Logger log = LoggerFactory.getLogger(EventRetry.class);

	/** As esperas, pela contagem de falhas do tipo (a partir da 5ª, a última). */
	static final List<Duration> WAITS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
			Duration.ofHours(2), Duration.ofHours(12));

	/** Na 5ª falha do item a publicação para. */
	static final int ITEM_FAILURE_LIMIT = 5;

	private static final Duration KEEP_COMPLETED = Duration.ofDays(30);

	private static final int ERROR_LENGTH = 500;

	private final SqliteEventPublicationRepository repository;

	private final Consumer<Set<UUID>> resubmitter;

	private final TaskScheduler scheduler;

	private final Clock clock;

	/** Quando esta execução nasceu: a publicação anterior a isto foi largada por outra execução (#618). */
	private final Instant startedAt;

	private ScheduledFuture<?> pending;

	private Instant pendingAt;

	/** A subida já marcou as largadas como falhas (a nova tentativa não repete) e o que ela já reenviou (#604). */
	private boolean staleSwept;

	private final Set<UUID> sentOnStart = new java.util.HashSet<>();

	/**
	 * O {@link FailedEventPublications} só reenvia o que está em {@code FAILED}, e só depois de ler o lote: o filtro
	 * entra depois do limite. Por isso o lote e o "em voo" não limitam nada aqui (quem decide o que sai é o
	 * {@code resubmitter}, por id), e a publicação que não está em {@code FAILED} é marcada antes ({@link #start()}).
	 */
	@Autowired
	EventRetry(SqliteEventPublicationRepository repository, ObjectProvider<FailedEventPublications> publications,
			TaskScheduler taskScheduler, Clock clock) {
		this(repository, ids -> publications.getObject()
			.resubmit(ResubmissionOptions.defaults()
				.withMaxInFlight(Integer.MAX_VALUE)
				.withBatchSize(Integer.MAX_VALUE)
				.withFilter(p -> ids.contains(p.getIdentifier()))), taskScheduler, clock);
	}

	/** Para os testes: o reenvio, o agendador e o relógio de fora. */
	EventRetry(SqliteEventPublicationRepository repository, Consumer<Set<UUID>> resubmitter, TaskScheduler scheduler,
			Clock clock) {
		this.repository = repository;
		this.resubmitter = resubmitter;
		this.scheduler = scheduler;
		this.clock = clock;
		this.startedAt = clock.instant();
		repository.whenCompleted(this::sourceIsBack);
	}

	/** Quando a espera da vez termina, dada a contagem de falhas do tipo. */
	static Duration waitFor(int failures) {
		return WAITS.get(Math.min(Math.max(failures, 1), WAITS.size()) - 1);
	}

	/** A exceção que o listener assíncrono deixou escapar: classifica e marca o reenvio. */
	void listenerFailed(Throwable error) {
		repository.takeLastFailureOnThisThread().ifPresentOrElse(id -> failed(id, error),
				() -> log.warn("Listener de evento falhou sem publicação conhecida: {}", error.toString(), error));
	}

	synchronized void failed(UUID id, Throwable error) {
		RetryState state = repository.retryState(id).orElse(null);
		if (state == null) {
			return;
		}
		boolean source = isSourceUnavailable(error);
		int sourceFailures = state.sourceFailures() + (source ? 1 : 0);
		int itemFailures = state.itemFailures() + (source ? 0 : 1);
		Instant next;
		if (source) {
			next = clock.instant().plus(waitFor(sourceFailures));
		}
		else if (itemFailures >= ITEM_FAILURE_LIMIT) {
			next = null;
		}
		else {
			next = clock.instant().plus(waitFor(itemFailures));
		}
		repository.recordFailure(id, describe(error), source, sourceFailures, itemFailures, next);
		log.warn("Publicação {} ({}) falhou ({}): {}", id, state.listenerId(), source ? "fonte fora" : "erro do item",
				error.toString());
		reschedule();
	}

	/** A subida: reenvia na hora o que nunca foi tratado e recomeça a espera do que esperava. */
	@EventListener(ApplicationReadyEvent.class)
	synchronized void start() {
		staleSwept = false;
		sentOnStart.clear();
		startWithMemory();
	}

	/** A subida, sabendo o que uma tentativa anterior dela já fez (a nova tentativa não repete). */
	private void startWithMemory() {
		try {
			startUp();
		}
		catch (RuntimeException e) {
			// O banco é de um arquivo só: na subida outros gravadores (a carga, os listeners em segundo plano, os
			// bootstraps) disputam o lock, e um SQLITE_BUSY aqui derrubaria o contexto inteiro (#604). O reenvio não
			// some: recomeça em 1 minuto, como o resubmit que falha.
			log.warn("Não foi possível reenviar as publicações na subida, nova tentativa em 1 minuto: {}", e.toString(), e);
			cancelPending();
			pendingAt = clock.instant().plus(waitFor(1));
			pending = scheduler.schedule(this::startAgain, pendingAt);
		}
	}

	/** A nova tentativa da subida: a hora marcada já passou, então o agendamento pendente é este e se limpa. */
	synchronized void startAgain() {
		pending = null;
		pendingAt = null;
		startWithMemory();
	}

	private void startUp() {
		Instant now = clock.instant();
		// O que o Cofre largou no meio (PUBLISHED, PROCESSING ou RESUBMITTED) vira FAILED: só o FAILED é reenviável.
		// Só na primeira tentativa: numa nova tentativa da subida (#604) o que está em andamento é desta execução.
		if (!staleSwept) {
			staleSwept = true;
			try {
				repository.markStaleFailed(startedAt);
			}
			catch (RuntimeException e) {
				log.warn("Não foi possível marcar as publicações largadas como falhas: {}", e.toString(), e);
			}
		}
		Set<UUID> untouched = new java.util.LinkedHashSet<>();
		for (RetryState state : repository.incomplete()) {
			if (!state.publicationDate().isBefore(startedAt)) {
				// desta execução: o listener ainda roda ou a falha já marcou a hora dela (#618)
				continue;
			}
			if (state.sourceFailures() == 0 && state.itemFailures() == 0) {
				untouched.add(state.id());
			}
			else if (!isParked(state)) {
				repository.scheduleRetry(state.id(), now.plus(waitFor(Math.max(state.sourceFailures(), state.itemFailures()))));
			}
		}
		// o que a tentativa anterior já reenviou não sai de novo
		untouched.removeAll(sentOnStart);
		if (!resubmit(untouched)) {
			// não saíram (banco ocupado): a subida inteira recomeça em 1 minuto, sem dar o que não saiu por enviado
			throw new IllegalStateException("As publicações da subida não foram reenviadas");
		}
		sentOnStart.addAll(untouched);
		repository.deleteCompletedPublicationsBefore(now.minus(KEEP_COMPLETED));
		reschedule();
	}

	/** A hora marcada chegou: reenvia as vencidas e reagenda. */
	synchronized void fire() {
		pending = null;
		pendingAt = null;
		try {
			Set<UUID> due = repository.due(clock.instant()).stream().map(RetryState::id).collect(Collectors.toSet());
			resubmit(due);
			repository.deleteCompletedPublicationsBefore(clock.instant().minus(KEEP_COMPLETED));
		}
		catch (RuntimeException e) {
			log.warn("Falha ao reenviar as publicações vencidas: {}", e.toString(), e);
		}
		finally {
			reschedule();
		}
	}

	/**
	 * O "tentar de novo" da tela: as paradas recomeçam do zero, e as que esperam a fonte mantêm a contagem (se a fonte
	 * continua fora, a espera seguinte é a da vez, #550); todas são reenviadas na hora. Devolve quantas.
	 */
	synchronized int retryNow() {
		try {
			Set<UUID> parked = repository.incomplete().stream().filter(EventRetry::isParked).map(RetryState::id)
				.collect(Collectors.toSet());
			Set<UUID> all = new java.util.LinkedHashSet<>(parked);
			repository.waitingForSource().forEach(state -> all.add(state.id()));
			// vencidas agora: se o reenvio abaixo não sair, o despertador as pega, e nenhuma fica sem hora marcada
			repository.resetFailures(parked, clock.instant());
			boolean sent = resubmit(all);
			reschedule();
			return sent ? all.size() : 0;
		}
		catch (RuntimeException e) {
			// O banco ocupado não vira erro 500 para a pessoa (#618): nada foi reenviado agora. O que ainda não foi
			// zerado segue como estava, e o que já foi zerado tem a hora marcada; ela pode tentar de novo.
			log.warn("Não foi possível reenviar agora: {}", e.toString(), e);
			rescheduleQuietly();
			return 0;
		}
	}

	/**
	 * A fonte voltou por outro caminho que não um reenvio (a busca feita pela pessoa deu certo, #550): as publicações do
	 * listener (pelo pedaço do nome) que esperavam a fonte são reenviadas na hora, como quando uma delas conclui.
	 */
	void sourceIsBackFor(String listener) {
		try {
			repository.waitingForSource().stream()
				.map(RetryState::listenerId)
				.filter(id -> id.contains(listener))
				.distinct()
				.forEach(this::sourceIsBack);
		}
		catch (RuntimeException e) {
			log.warn("Não foi possível reenviar as publicações que esperavam a fonte: {}", e.toString(), e);
		}
	}

	/** Quem chama (o fim de uma publicação que deu certo, a busca da pessoa) não tem o que fazer com o banco ocupado. */
	private void sourceIsBack(String listenerId) {
		try {
			Set<UUID> waiting = repository.waitingForSource(listenerId).stream().map(RetryState::id)
				.collect(Collectors.toSet());
			if (!waiting.isEmpty()) {
				resubmit(waiting);
				synchronized (this) {
					reschedule();
				}
			}
		}
		catch (RuntimeException e) {
			log.warn("Não foi possível reenviar as publicações de {} que esperavam a fonte: {}", listenerId, e.toString(), e);
		}
	}

	/**
	 * Reenvia: tira a hora marcada e entrega ao registro. Devolve se saiu. Se não saiu, tenta marcar o reenvio para
	 * dali a 1 minuto; se nem isso (o banco ocupado), a publicação fica como estava, com a hora que já tinha.
	 */
	private boolean resubmit(Set<UUID> ids) {
		if (ids.isEmpty()) {
			return true;
		}
		try {
			repository.clearRetry(ids);
			resubmitter.accept(ids);
			return true;
		}
		catch (RuntimeException e) {
			log.warn("Não foi possível reenviar {} publicação(ões): {}", ids.size(), e.toString(), e);
			retryInOneMinute(ids);
			return false;
		}
	}

	/** Sem hora marcada a publicação ficaria esquecida até a próxima subida: tenta de novo em 1 minuto. */
	private void retryInOneMinute(Set<UUID> ids) {
		Instant again = clock.instant().plus(waitFor(1));
		try {
			ids.forEach(id -> repository.scheduleRetry(id, again));
		}
		catch (RuntimeException e) {
			// Desiste na primeira falha: cada tentativa espera o busy_timeout inteiro.
			log.warn("Não foi possível marcar o reenvio de {} publicação(ões): {}", ids.size(), e.toString(), e);
		}
	}

	private void reschedule() {
		Instant earliest = repository.earliestRetry().orElse(null);
		if (earliest == null) {
			cancelPending();
			return;
		}
		if (pending != null && earliest.equals(pendingAt)) {
			return;
		}
		cancelPending();
		pendingAt = earliest;
		pending = scheduler.schedule(this::fire, earliest);
	}

	/** Para o caminho que já falhou: tenta rearmar o despertador e, se o banco segue ocupado, não falha de novo. */
	private void rescheduleQuietly() {
		try {
			reschedule();
		}
		catch (RuntimeException e) {
			log.warn("Não foi possível rearmar o despertador dos reenvios: {}", e.toString(), e);
		}
	}

	private void cancelPending() {
		if (pending != null) {
			pending.cancel(false);
		}
		pending = null;
		pendingAt = null;
	}

	private static boolean isParked(RetryState state) {
		return isParked(state.itemFailures(), state.nextRetryAt());
	}

	/** Parada: o erro do próprio item chegou ao limite e não há reenvio marcado. */
	static boolean isParked(int itemFailures, @Nullable Instant nextRetryAt) {
		return itemFailures >= ITEM_FAILURE_LIMIT && nextRetryAt == null;
	}

	private static boolean isSourceUnavailable(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause()) {
			if (t instanceof SourceUnavailableException) {
				return true;
			}
		}
		return false;
	}

	private static String describe(Throwable error) {
		String text = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
		return text.length() > ERROR_LENGTH ? text.substring(0, ERROR_LENGTH) : text;
	}
}
