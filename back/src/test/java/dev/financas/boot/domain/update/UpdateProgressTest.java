package dev.financas.boot.domain.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.update.UpdateProgress.State;

/**
 * O estado da atualização pelos dois arquivos: o pedido (gravado pelo app) e o resultado (gravado
 * pela tarefa, que repete o instante do pedido que atendeu).
 */
class UpdateProgressTest {

	private static final Instant ASKED = Instant.parse("2026-10-15T12:00:00Z");

	private static final AppVersion V2 = AppVersion.parse("1.2.0");

	private static final UpdateRequest REQUEST = new UpdateRequest(V2, ASKED);

	private static final AppVersion V1 = AppVersion.parse("1.1.0");

	private static UpdateProgress at(Optional<UpdateRequest> request, Optional<UpdateResult> result, Duration later) {
		return UpdateProgress.of(request, result, V1, ASKED.plus(later));
	}

	@Test
	void withoutARequestNothingIsRunning() {
		UpdateProgress progress = at(Optional.empty(), Optional.empty(), Duration.ZERO);

		assertThat(progress.state()).isEqualTo(State.IDLE);
		assertThat(progress.reason()).isEmpty();
		assertThat(progress.last()).isEmpty();
	}

	@Test
	void aRequestWithoutItsResultIsRunning() {
		UpdateResult older = UpdateResult.failed(AppVersion.parse("1.1.0"), "antiga", ASKED.minusSeconds(3600),
				ASKED.minusSeconds(3000));

		assertThat(at(Optional.of(REQUEST), Optional.empty(), Duration.ofMinutes(29)).state()).isEqualTo(State.RUNNING);
		assertThat(at(Optional.of(REQUEST), Optional.of(older), Duration.ofMinutes(1)).state())
			.isEqualTo(State.RUNNING);
	}

	@Test
	void aRequestWithoutResultAfterThirtyMinutesFailed() {
		UpdateProgress progress = at(Optional.of(REQUEST), Optional.empty(), Duration.ofMinutes(30));

		assertThat(progress.state()).isEqualTo(State.FAILED);
		assertThat(progress.reason()).contains("A atualização para a 1.2.0 não terminou em 30 minutos.");
	}

	@Test
	void theResultOfTheRequestEndsIt() {
		UpdateResult ok = UpdateResult.succeeded(V2, ASKED, ASKED.plusSeconds(60));

		UpdateProgress progress = at(Optional.of(REQUEST), Optional.of(ok), Duration.ofMinutes(2));

		assertThat(progress.state()).isEqualTo(State.IDLE);
		assertThat(progress.last()).contains(ok);
	}

	@Test
	void aFailedResultOfTheRequestTellsWhy() {
		UpdateResult failed = UpdateResult.failed(V2, "SHA256 não confere", ASKED, ASKED.plusSeconds(60));

		UpdateProgress progress = at(Optional.of(REQUEST), Optional.of(failed), Duration.ofHours(5));

		assertThat(progress.state()).isEqualTo(State.FAILED);
		assertThat(progress.reason()).contains("SHA256 não confere");
		assertThat(progress.last()).contains(failed);
	}

	@Test
	void aResultWithoutRequestIsOnlyTheLastOne() {
		UpdateResult ok = UpdateResult.succeeded(V2, ASKED, ASKED.plusSeconds(60));

		UpdateProgress progress = at(Optional.empty(), Optional.of(ok), Duration.ofDays(1));

		assertThat(progress.state()).isEqualTo(State.IDLE);
		assertThat(progress.last()).contains(ok);
	}

	@Test
	void aRequestForTheVersionAlreadyRunningIsDone() {
		// a nova já subiu e a tarefa ainda não gravou o resultado, ou a versão foi instalada à mão depois
		// de uma falha: nada em andamento, nada falhou
		UpdateResult failed = UpdateResult.failed(V2, "SHA256 não confere", ASKED, ASKED.plusSeconds(60));

		assertThat(UpdateProgress.of(Optional.of(REQUEST), Optional.empty(), V2, ASKED.plusSeconds(30)).state())
			.isEqualTo(State.IDLE);
		assertThat(UpdateProgress.of(Optional.of(REQUEST), Optional.of(failed), V2, ASKED.plus(Duration.ofDays(2))).state())
			.isEqualTo(State.IDLE);
		assertThat(UpdateProgress.of(Optional.of(REQUEST), Optional.empty(), AppVersion.parse("1.3.0"), ASKED.plus(Duration.ofHours(1))).state())
			.isEqualTo(State.IDLE);
	}

	@Test
	void withAnUnknownCurrentVersionTheFilesDecide() {
		assertThat(UpdateProgress.of(Optional.of(REQUEST), Optional.empty(), null, ASKED.plusSeconds(30)).state())
			.isEqualTo(State.RUNNING);
	}

	@Test
	void aFailedResultNeedsAReason() {
		UpdateResult failed = UpdateResult.failed(V2, "  ", ASKED, ASKED);

		assertThat(failed.reason()).contains("A atualização para a 1.2.0 falhou.");
	}
}
