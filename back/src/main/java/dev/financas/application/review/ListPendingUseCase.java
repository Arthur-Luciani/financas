package dev.financas.application.review;

import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: a fila de revisao - transacoes sem categoria, da mais antiga para a mais
 * nova. A revisao e feita mes a mes ("Revisar agosto"), entao aceita filtrar pelo mes.
 */
@Component
public class ListPendingUseCase {

	private final TransactionRepository transactionRepository;

	public ListPendingUseCase(TransactionRepository transactionRepository) {
		this.transactionRepository = transactionRepository;
	}

	/** @param period mes da fila; nulo para todos os meses */
	public List<Transaction> execute(YearMonth period) {
		List<Transaction> pending = transactionRepository.findPending();
		return period == null ? pending : pending.stream().filter(t -> YearMonth.from(t.date()).equals(period)).toList();
	}
}
