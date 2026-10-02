package dev.financas.infra.transaction;

import java.util.List;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/**
 * Repositorio tecnico Spring Data JDBC. Datas como {@code String} ISO ("2026-08-01"), que
 * ordenam corretamente como texto.
 */
interface SpringDataTransactionRepository extends CrudRepository<TransactionEntity, Long> {

	@Query("""
			SELECT * FROM bank_transaction
			WHERE posted_on >= :from AND posted_on <= :to
			ORDER BY posted_on, statement_id, line_number""")
	List<TransactionEntity> findPostedBetween(String from, String to);

	@Query("SELECT * FROM bank_transaction WHERE category_id IS NULL ORDER BY posted_on, statement_id, line_number")
	List<TransactionEntity> findPending();

	@Query("SELECT * FROM bank_transaction WHERE category_source = :source")
	List<TransactionEntity> findByCategorySource(String source);

	@Query("SELECT * FROM bank_transaction WHERE statement_id = :statementId ORDER BY line_number")
	List<TransactionEntity> findByStatement(long statementId);

	@Query("SELECT * FROM bank_transaction ORDER BY posted_on, statement_id, line_number")
	List<TransactionEntity> findAllOrdered();
}
