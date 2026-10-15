package dev.financas.boot.domain.update;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * O que a tarefa de atualização gravou no fim: se deu certo, a versão pedida, o motivo da falha, o
 * instante do pedido que ela atendeu e quando terminou.
 *
 * @param requestedAt o {@link UpdateRequest#requestedAt()} do pedido atendido (é o que liga os dois)
 */
public record UpdateResult(boolean succeeded, AppVersion version, Optional<String> reason, Instant requestedAt,
		Instant finishedAt) {

	public UpdateResult {
		Objects.requireNonNull(version, "version");
		Objects.requireNonNull(requestedAt, "requestedAt");
		Objects.requireNonNull(finishedAt, "finishedAt");
		reason = reason.map(String::strip).filter(text -> !text.isEmpty());
		if (!succeeded && reason.isEmpty()) {
			reason = Optional.of("A atualização para a " + version + " falhou.");
		}
	}

	public static UpdateResult succeeded(AppVersion version, Instant requestedAt, Instant finishedAt) {
		return new UpdateResult(true, version, Optional.empty(), requestedAt, finishedAt);
	}

	public static UpdateResult failed(AppVersion version, String reason, Instant requestedAt, Instant finishedAt) {
		return new UpdateResult(false, version, Optional.ofNullable(reason), requestedAt, finishedAt);
	}

	/** Se este é o resultado do pedido. */
	public boolean answers(UpdateRequest request) {
		return requestedAt.equals(request.requestedAt());
	}
}
