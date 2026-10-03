package dev.financas.application.recurring;

import java.util.Set;

/**
 * Port dos grupos marcados como "nao e recorrente" (identidade de agrupamento, ver
 * {@code Classifier#groupKeyOf}), implementado por {@code infra.recurring}.
 */
public interface IgnoredRecurringRepository {

	Set<String> findAll();

	void add(String groupKey);

	void remove(String groupKey);
}
