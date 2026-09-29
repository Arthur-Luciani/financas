package dev.financas.application.recurring;

import java.util.Set;

/** Port dos favorecidos marcados como "nao e recorrente", implementado por {@code infra.recurring}. */
public interface IgnoredRecurringRepository {

	Set<String> findAll();

	void add(String counterpartyKey);

	void remove(String counterpartyKey);
}
