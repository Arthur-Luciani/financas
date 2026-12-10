package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * O estado do servidor do Ollama visto pelo Cofre (ADR-0054): o que o serviço mede (responde?) junto do que a bandeja
 * contou e do pedido de ligar. Sem mock: são só fatos e o relógio.
 */
class OllamaServerTest {

	private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

	private static TrayReport tray(boolean installed, boolean launching, long secondsAgo) {
		return new TrayReport(installed, launching, NOW.minusSeconds(secondsAgo));
	}

	@Test
	void respondingMeansRunningWhateverTheTraySays() {
		assertThat(new OllamaServer(true, null, null).status(NOW)).isEqualTo(OllamaStatus.RUNNING);
		assertThat(new OllamaServer(true, tray(false, false, 3), Instant.parse("2026-12-10T11:59:59Z")).status(NOW))
			.isEqualTo(OllamaStatus.RUNNING);
	}

	@Test
	void withoutATrayReportItIsNotPossibleToStartIt() {
		assertThat(new OllamaServer(false, null, null).status(NOW)).isEqualTo(OllamaStatus.NO_TRAY);
	}

	@Test
	void aReportThatIsTooOldMeansTheTrayIsGone() {
		OllamaServer server = new OllamaServer(false, tray(true, false, 31), null);

		assertThat(server.status(NOW)).isEqualTo(OllamaStatus.NO_TRAY);
		assertThat(server.canRequestStart(NOW)).isFalse();
	}

	@Test
	void aFreshReportMeansTheTrayIsThere() {
		assertThat(new OllamaServer(false, tray(true, false, 30), null).status(NOW)).isEqualTo(OllamaStatus.STOPPED);
	}

	@Test
	void notInstalledIsKnownOnlyByTheTray() {
		OllamaServer server = new OllamaServer(false, tray(false, false, 2), null);

		assertThat(server.status(NOW)).isEqualTo(OllamaStatus.NOT_INSTALLED);
		assertThat(server.canRequestStart(NOW)).isFalse();
	}

	@Test
	void stoppedWhenInstalledAndNothingIsHappening() {
		OllamaServer server = new OllamaServer(false, tray(true, false, 2), null);

		assertThat(server.status(NOW)).isEqualTo(OllamaStatus.STOPPED);
		assertThat(server.canRequestStart(NOW)).isTrue();
	}

	@Test
	void aPendingRequestMeansStartingUntilItExpires() {
		TrayReport tray = tray(true, false, 2);

		assertThat(new OllamaServer(false, tray, NOW.minusSeconds(10)).status(NOW)).isEqualTo(OllamaStatus.STARTING);
		assertThat(new OllamaServer(false, tray, NOW.minus(OllamaServer.REQUEST_TTL)).status(NOW))
			.isEqualTo(OllamaStatus.STOPPED);
	}

	@Test
	void theTrayLaunchingItMeansStartingEvenWithoutARequest() {
		assertThat(new OllamaServer(false, tray(true, true, 1), null).status(NOW)).isEqualTo(OllamaStatus.STARTING);
	}

	@Test
	void whileStartingAnotherRequestIsNotNeeded() {
		OllamaServer server = new OllamaServer(false, tray(true, true, 1), null);

		assertThat(server.canRequestStart(NOW)).isFalse();
	}

	@Test
	void aRequestIsPendingUntilTheTrayConfirmsItLaunchedTheServer() {
		OllamaServer requested = new OllamaServer(false, tray(true, false, 1), NOW.minusSeconds(3));

		assertThat(requested.startPending(NOW)).isTrue();
		assertThat(requested.launched().startPending(NOW)).isFalse();
		assertThat(requested.launched().startRequestedAt()).isNull();
	}

	@Test
	void anOllamaThatRespondsDropsThePendingRequestSoItDoesNotFireAfterALaterStop() {
		OllamaServer requested = new OllamaServer(false, tray(true, false, 1), NOW.minusSeconds(3));

		OllamaServer cameUp = requested.observed(true, null);
		OllamaServer stoppedAgain = cameUp.observed(false, null);

		assertThat(cameUp.startRequestedAt()).isNull();
		assertThat(stoppedAgain.startPending(NOW)).isFalse();
		assertThat(stoppedAgain.status(NOW)).isEqualTo(OllamaStatus.STOPPED);
	}

	@Test
	void aRequestThatExpiredIsNotPending() {
		assertThat(new OllamaServer(false, tray(true, false, 1), NOW.minus(OllamaServer.REQUEST_TTL)).startPending(NOW))
			.isFalse();
	}

	@Test
	void aServerThatRespondsHasNothingPending() {
		assertThat(new OllamaServer(true, tray(true, false, 1), NOW.minusSeconds(3)).startPending(NOW)).isFalse();
	}

	@Test
	void requestingStoresTheMomentAndOnlyWhenItCanBeStarted() {
		OllamaServer stopped = new OllamaServer(false, tray(true, false, 1), null);

		assertThat(stopped.requested(NOW).startRequestedAt()).isEqualTo(NOW);
		assertThat(stopped.requested(NOW).status(NOW)).isEqualTo(OllamaStatus.STARTING);
	}
}
