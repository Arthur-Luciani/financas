package dev.financas.boot.domain.update;

import java.time.Instant;
import java.util.Objects;

/** O pedido de atualização que o app grava para a tarefa: a versão que ele mostrou e quando. */
public record UpdateRequest(AppVersion version, Instant requestedAt) {

	public UpdateRequest {
		Objects.requireNonNull(version, "version");
		Objects.requireNonNull(requestedAt, "requestedAt");
	}
}
