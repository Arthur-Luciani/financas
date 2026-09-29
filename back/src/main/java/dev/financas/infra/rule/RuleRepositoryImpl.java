package dev.financas.infra.rule;

import java.util.Optional;

import org.springframework.stereotype.Repository;

import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.rule.CategorizationRule;

/** Implementacao do port {@link RuleRepository} via Spring Data JDBC. */
@Repository
class RuleRepositoryImpl implements RuleRepository {

	private final SpringDataRuleRepository jdbcRepository;

	RuleRepositoryImpl(SpringDataRuleRepository jdbcRepository) {
		this.jdbcRepository = jdbcRepository;
	}

	@Override
	public CategorizationRule save(CategorizationRule rule) {
		return jdbcRepository.save(RuleEntity.from(rule)).toDomain();
	}

	@Override
	public Optional<CategorizationRule> findByCounterpartyKey(String counterpartyKey) {
		return jdbcRepository.findByCounterpartyKey(counterpartyKey).map(RuleEntity::toDomain);
	}

	@Override
	public void deleteById(long id) {
		jdbcRepository.deleteById(id);
	}

	@Override
	public long count() {
		return jdbcRepository.count();
	}
}
