package dev.financas.application.history;

import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * As decisoes sobre uma transacao, num momento: o que o historico guarda antes e depois.
 * Os fatos do extrato (data, valor, favorecido) ficam de fora: nao sao decisoes.
 */
public record TransactionDecision(Long categoryId, CategorySource source, boolean extraordinary, String title,
		String note) {

	public static TransactionDecision of(Transaction transaction) {
		return new TransactionDecision(transaction.categoryId(), transaction.categorySource(),
				transaction.extraordinary(), transaction.title(), transaction.note());
	}
}
