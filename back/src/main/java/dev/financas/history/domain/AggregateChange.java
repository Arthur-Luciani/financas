package dev.financas.history.domain;

import java.util.Objects;

/**
 * O antes e o depois de um agregado numa alteração, como fotografia (o estado inteiro). Nulo antes = o
 * agregado foi criado; nulo depois = foi apagado.
 */
public record AggregateChange(AggregateKey key, Object before, Object after) {

	public AggregateChange {
		Objects.requireNonNull(key, "key must not be null");
		if (before == null && after == null) {
			throw new IllegalArgumentException("Uma mudança tem antes ou depois");
		}
	}

	public boolean isCreation() {
		return before == null;
	}

	public boolean isDeletion() {
		return after == null;
	}
}
