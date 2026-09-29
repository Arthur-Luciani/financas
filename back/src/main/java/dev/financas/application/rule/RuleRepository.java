package dev.financas.application.rule;

import java.util.Optional;

import dev.financas.domain.rule.CategorizationRule;

/** Port de persistencia de {@link CategorizationRule}, implementado por {@code infra.rule}. */
public interface RuleRepository {

	CategorizationRule save(CategorizationRule rule);

	Optional<CategorizationRule> findByCounterpartyKey(String counterpartyKey);

	void deleteById(long id);

	long count();
}
