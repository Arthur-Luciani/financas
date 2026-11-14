package dev.financas.classification.application.resolution;

import java.time.LocalDate;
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

	/**
	 * O uso de uma regra: quantas transações a seguem (dela vem o nome, a conta ou o extraordinário, na resolução
	 * gravada) e a data da mais recente.
	 */
	record RuleUse(int count, LocalDate last) {
	}

	/** O uso de cada regra seguida por alguma transação, pela regra; agregado no banco (#558, etapa 3). */
	Map<Long, RuleUse> ruleUses();
}
