package dev.financas.boot.web.background;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.boot.application.background.BackgroundPublications.Failure;
import dev.financas.boot.application.background.BackgroundPublications.State;
import dev.financas.boot.application.background.BackgroundUseCase;

/** A seção "Em segundo plano" da tela Sistema (ADR-0045): o que falhou e o "tentar de novo". */
@RestController
@RequestMapping("/api/background")
class BackgroundController {

	private final BackgroundUseCase background;

	BackgroundController(BackgroundUseCase background) {
		this.background = background;
	}

	@GetMapping
	BackgroundView get() {
		return new BackgroundView(background.failures().stream().map(FailureView::of).toList());
	}

	/** Reenvia na hora as publicações paradas e as que esperam a fonte; devolve quantas. */
	@PostMapping("/retry")
	RetryView retry() {
		return new RetryView(background.retry());
	}

	record BackgroundView(List<FailureView> failures) {
	}

	record RetryView(int resubmitted) {
	}

	/** {@code nextRetryAt} nulo quando parou; {@code source} nulo quando o trabalho não usa fonte externa. */
	record FailureView(String id, String work, String subject, String error, State state, @Nullable String source,
			int attempts, @Nullable Instant nextRetryAt) {

		static FailureView of(Failure failure) {
			return new FailureView(failure.id(), failure.work(), failure.subject(), failure.error(), failure.state(),
					failure.source(), failure.attempts(), failure.nextRetryAt());
		}
	}
}
