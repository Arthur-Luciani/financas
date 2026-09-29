package dev.financas.infra.rule;

import java.util.Optional;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** Repositorio tecnico Spring Data JDBC - detalhe de implementacao de {@code infra}. */
interface SpringDataRuleRepository extends CrudRepository<RuleEntity, Long> {

	@Query("SELECT * FROM categorization_rule WHERE counterparty_key = :key")
	Optional<RuleEntity> findByCounterpartyKey(String key);
}
