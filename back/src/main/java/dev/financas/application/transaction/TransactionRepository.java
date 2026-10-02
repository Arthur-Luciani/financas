package dev.financas.application.transaction;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/** Port de persistencia de {@link Transaction}, implementado por {@code infra.transaction}. */
public interface TransactionRepository {

	Transaction save(Transaction transaction);

	List<Transaction> saveAll(List<Transaction> transactions);

	Optional<Transaction> findById(long id);

	/** Transacoes com data de lancamento no mes, em ordem de data e de extrato. */
	List<Transaction> findByPeriod(YearMonth period);

	/** Transacoes sem categoria, de todos os meses, em ordem de data e de extrato. */
	List<Transaction> findPending();

	List<Transaction> findByCategorySource(CategorySource source);

	/** As transacoes de um extrato, na ordem das linhas. */
	List<Transaction> findByStatement(long statementId);

	/** Todas as transacoes, em ordem de data e de extrato. */
	List<Transaction> findAll();
}
