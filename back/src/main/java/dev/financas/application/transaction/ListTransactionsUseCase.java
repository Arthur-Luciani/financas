package dev.financas.application.transaction;

import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.domain.transaction.Transaction;

/** Caso de uso: listar as transacoes de um mes. */
@Component
public class ListTransactionsUseCase {

	private final TransactionRepository transactionRepository;

	public ListTransactionsUseCase(TransactionRepository transactionRepository) {
		this.transactionRepository = transactionRepository;
	}

	public List<Transaction> execute(YearMonth period) {
		return transactionRepository.findByPeriod(period);
	}
}
