package dev.financas.application.review;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.Transaction;

/** Caso de uso: a fila de revisao - transacoes sem categoria, da mais antiga para a mais nova. */
@Component
public class ListPendingUseCase {

	private final TransactionRepository transactionRepository;

	public ListPendingUseCase(TransactionRepository transactionRepository) {
		this.transactionRepository = transactionRepository;
	}

	public List<Transaction> execute() {
		return transactionRepository.findPending();
	}
}
