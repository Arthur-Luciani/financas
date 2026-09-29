package dev.financas.application.transaction;

import java.time.YearMonth;
import java.util.List;

import dev.financas.domain.transaction.Transaction;

/** Port de persistencia de {@link Transaction}, implementado por {@code infra.transaction}. */
public interface TransactionRepository {

	List<Transaction> saveAll(List<Transaction> transactions);

	/** Transacoes com data de lancamento no mes, em ordem de data e de extrato. */
	List<Transaction> findByPeriod(YearMonth period);
}
