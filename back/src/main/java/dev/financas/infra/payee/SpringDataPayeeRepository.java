package dev.financas.infra.payee;

import java.util.Optional;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** Repositorio tecnico Spring Data JDBC - detalhe de implementacao de {@code infra}. */
interface SpringDataPayeeRepository extends CrudRepository<PayeeEntity, Long> {

	@Query("SELECT payee_id FROM payee_alias WHERE counterparty_key = :key")
	Optional<Long> findIdByKey(String key);
}
