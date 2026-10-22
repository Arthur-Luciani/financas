package dev.financas.ledger.application.transaction;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.ledger.domain.transaction.Transaction;

/** Caso de uso: ler transações (uma, ou as de um período pela data da operação). */
@Component
public class GetTransactionsUseCase {

	private final TransactionRepository transactions;

	public GetTransactionsUseCase(TransactionRepository transactions) {
		this.transactions = transactions;
	}

	public Transaction get(long id) {
		return transactions.findExisting(id);
	}

	/**
	 * Lista as transações de um período.
	 *
	 * @param accountId nula = todas as contas
	 */
	public List<Transaction> list(LocalDate from, LocalDate to, Long accountId) {
		if (to.isBefore(from)) {
			throw new IllegalArgumentException("O período termina antes de começar");
		}
		return transactions.findByPeriod(from, to, accountId);
	}
}
