package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * DTO de saida de uma transacao.
 *
 * @param counterpartyKey   favorecido normalizado (chave das regras); nulo sem favorecido
 * @param rememberByDefault falso para favorecido generico ou pessoa: a tela sugere
 *                          corrigir item a item em vez de criar/corrigir a regra
 * @param note              anotacao do usuario ("aula de bateria"); nula se nao ha
 * @param title             nome dado pelo usuario ("Churrasco"); nulo se nao ha
 * @param name              o nome para a tela: o dado pelo usuario ou, sem ele,
 *                          {@code originalName}
 * @param originalName      o que o extrato diz: favorecido, a descricao se nao ha
 *                          favorecido, ou "Rendimento da aplicacao"
 * @param nameSource        de onde veio {@code name}: {@code MANUAL} ou {@code ORIGINAL}
 */
public record TransactionResponse(long id, LocalDate date, LocalDate purchaseDate, String kind, String description,
		String counterparty, BigDecimal amount, Long categoryId, String categorySource, boolean extraordinary,
		String counterpartyKey, boolean rememberByDefault, String note, String title, String name,
		String originalName, String nameSource) {

	public static TransactionResponse from(Transaction transaction) {
		return new TransactionResponse(transaction.id(), transaction.date(), transaction.purchaseDate(),
				transaction.kind().name(), transaction.description(), transaction.counterparty(),
				transaction.amount(), transaction.categoryId(),
				transaction.categorySource() == null ? null : transaction.categorySource().name(),
				transaction.extraordinary(), transaction.counterpartyKey(), transaction.remembersByDefault(),
				transaction.note(), transaction.title(), name(transaction), originalName(transaction),
				transaction.title() != null ? "MANUAL" : "ORIGINAL");
	}

	static String name(Transaction transaction) {
		return transaction.title() != null ? transaction.title() : originalName(transaction);
	}

	/** Rendimento nao tem favorecido; o resto mostra o favorecido ou, sem ele, a descricao. */
	static String originalName(Transaction transaction) {
		if (transaction.kind() == TransactionKind.INVESTMENT_YIELD) {
			return "Rendimento da aplicação";
		}
		return transaction.counterparty() != null ? transaction.counterparty() : transaction.description();
	}
}
