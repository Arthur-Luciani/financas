package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.financas.domain.transaction.Transaction;

/**
 * DTO de saida de uma transacao.
 *
 * @param counterpartyKey   favorecido normalizado (chave das regras); nulo sem favorecido
 * @param rememberByDefault falso para favorecido generico ou pessoa: a tela sugere
 *                          corrigir item a item em vez de criar/corrigir a regra
 * @param note              anotacao do usuario ("aula de bateria"); nula se nao ha
 */
public record TransactionResponse(long id, LocalDate date, LocalDate purchaseDate, String kind, String description,
		String counterparty, BigDecimal amount, Long categoryId, String categorySource, boolean extraordinary,
		String counterpartyKey, boolean rememberByDefault, String note) {

	public static TransactionResponse from(Transaction transaction) {
		return new TransactionResponse(transaction.id(), transaction.date(), transaction.purchaseDate(),
				transaction.kind().name(), transaction.description(), transaction.counterparty(),
				transaction.amount(), transaction.categoryId(),
				transaction.categorySource() == null ? null : transaction.categorySource().name(),
				transaction.extraordinary(), transaction.counterpartyKey(), transaction.remembersByDefault(),
				transaction.note());
	}
}
