package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.financas.domain.transaction.Transaction;

/** DTO de saida de uma transacao. */
public record TransactionResponse(long id, LocalDate date, LocalDate purchaseDate, String kind, String description,
		String counterparty, BigDecimal amount, Long categoryId, String categorySource, boolean extraordinary) {

	public static TransactionResponse from(Transaction transaction) {
		return new TransactionResponse(transaction.id(), transaction.date(), transaction.purchaseDate(),
				transaction.kind().name(), transaction.description(), transaction.counterparty(),
				transaction.amount(), transaction.categoryId(),
				transaction.categorySource() == null ? null : transaction.categorySource().name(),
				transaction.extraordinary());
	}
}
