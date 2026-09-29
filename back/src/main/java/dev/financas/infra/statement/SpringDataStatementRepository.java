package dev.financas.infra.statement;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/**
 * Repositorio tecnico Spring Data JDBC. Os parametros de periodo sao {@code String}
 * ("2026-08") de proposito: a comparacao e feita no SQL sobre o TEXT gravado, e o formato
 * ISO ordena corretamente como texto.
 */
interface SpringDataStatementRepository extends CrudRepository<StatementEntity, Long> {

	@Query("SELECT * FROM statement WHERE account = :account AND period = :period")
	Optional<StatementEntity> findByAccountAndPeriod(String account, String period);

	@Query("SELECT * FROM statement WHERE account = :account AND period < :period ORDER BY period DESC LIMIT 1")
	Optional<StatementEntity> findLatestBefore(String account, String period);

	@Query("SELECT * FROM statement WHERE account = :account AND period > :period ORDER BY period ASC LIMIT 1")
	Optional<StatementEntity> findEarliestAfter(String account, String period);

	@Query("SELECT * FROM statement ORDER BY period, account")
	List<StatementEntity> findAllOrdered();
}
