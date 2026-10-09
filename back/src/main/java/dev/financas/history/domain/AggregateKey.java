package dev.financas.history.domain;

import java.util.Objects;

/**
 * O agregado que mudou: o tipo (dito pelo contexto dono, como {@code "transaction"} ou
 * {@code "account"}) e o id. O histórico não conhece os tipos: cada contexto registra os seus.
 */
public record AggregateKey(String type, long id) {

	public AggregateKey {
		Objects.requireNonNull(type, "type must not be null");
		if (type.isBlank()) {
			throw new IllegalArgumentException("O tipo do agregado não pode ficar vazio");
		}
	}
}
