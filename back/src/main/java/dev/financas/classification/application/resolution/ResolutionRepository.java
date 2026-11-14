package dev.financas.classification.application.resolution;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import dev.financas.classification.domain.classifier.Resolution;

/**
 * Port da resolução gravada (ADR-0012, item 9; ADR-0017). Derivada: gravar não passa pelo
 * histórico. Sai junto com a transação.
 */
public interface ResolutionRepository {

	Optional<Resolution> find(long transactionId);

	/** Todas, pela transação. */
	Map<Long, Resolution> findAll();

	/** As destas transações, pela transação (as sem resolução gravada ficam de fora). */
	Map<Long, Resolution> findByTransactions(Collection<Long> transactionIds);

	void save(long transactionId, Resolution resolution);
}
