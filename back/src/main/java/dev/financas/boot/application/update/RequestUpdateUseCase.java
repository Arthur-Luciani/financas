package dev.financas.boot.application.update;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.domain.update.ReleaseSelection.Offer;
import dev.financas.boot.domain.update.UpdateProgress;
import dev.financas.boot.domain.update.UpdateRequest;

/**
 * Caso de uso: atualizar para a versão nova, com um toque (ADR-0025, item 8). Só a versão que o app
 * mostrou, uma de cada vez, e só numa instalação com a tarefa. Espera a sincronização em andamento
 * terminar (até 2 min), grava o pedido (é dele que a tarefa lê a versão) e dispara a tarefa, que
 * para o serviço, instala e sobe de novo.
 */
@Component
public class RequestUpdateUseCase {

	private static final Logger log = LoggerFactory.getLogger(RequestUpdateUseCase.class);

	static final Duration WAIT_FOR_SYNC = Duration.ofMinutes(2);

	private final CheckForUpdateUseCase check;

	private final UpdateStateStore store;

	private final UpdateLauncher launcher;

	private final BackgroundWork background;

	private final Clock clock;

	public RequestUpdateUseCase(CheckForUpdateUseCase check, UpdateStateStore store, UpdateLauncher launcher,
			BackgroundWork background, Clock clock) {
		this.check = check;
		this.store = store;
		this.launcher = launcher;
		this.background = background;
		this.clock = clock;
	}

	/**
	 * Pede a atualização para a versão dada.
	 *
	 * @throws IllegalStateException sem a tarefa, com uma atualização em andamento, se a versão não é
	 *                               a nova ou se a tarefa não começou
	 */
	public synchronized UpdateStatus request(AppVersion version) {
		if (!launcher.available()) {
			throw new IllegalStateException(
					"Esta instalação não atualiza pelo app: para atualizar, rode o instalador da versão nova.");
		}
		UpdateStatus status = check.status();
		if (status.progress().state() == UpdateProgress.State.RUNNING) {
			throw new IllegalStateException("Já há uma atualização em andamento.");
		}
		Optional<AppVersion> offered = status.offer().map(Offer::version);
		if (!offered.equals(Optional.of(version))) {
			throw new IllegalStateException("A " + version + " não é a versão nova disponível"
					+ offered.map(it -> " (é a " + it + ")").orElse("") + ".");
		}
		background.awaitIdle(WAIT_FOR_SYNC);
		UpdateRequest request = new UpdateRequest(version, clock.instant().truncatedTo(ChronoUnit.MILLIS));
		store.save(request);
		try {
			launcher.launch();
		}
		catch (RuntimeException e) {
			store.discard(request);
			throw new IllegalStateException("Não deu para iniciar a atualização: " + e.getMessage(), e);
		}
		log.info("Atualização para a {} pedida", version);
		return check.status();
	}
}
