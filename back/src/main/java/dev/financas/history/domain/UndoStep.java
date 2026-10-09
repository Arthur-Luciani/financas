package dev.financas.history.domain;

import java.util.Objects;

/**
 * Um passo do desfazer: deixar o agregado como {@code state}, ou apagá-lo (sem estado).
 *
 * @param state o estado a restaurar; nulo = apagar
 */
public record UndoStep(AggregateKey key, Object state) {

	public UndoStep {
		Objects.requireNonNull(key, "key must not be null");
	}

	public boolean removes() {
		return state == null;
	}
}
