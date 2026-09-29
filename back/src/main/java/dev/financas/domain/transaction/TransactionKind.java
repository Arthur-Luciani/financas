package dev.financas.domain.transaction;

/**
 * Natureza da movimentacao no extrato, independente de banco. O adapter de leitura de
 * cada banco (ex.: {@code infra.statement.SantanderStatementParser}) traduz o texto do
 * extrato para um destes valores.
 */
public enum TransactionKind {
	DEBIT_CARD,
	PIX_SENT,
	PIX_RECEIVED,
	PIX_RETURNED,
	TRANSFER_SENT,
	TRANSFER_RECEIVED,
	BILL_PAYMENT,
	INVESTMENT_YIELD,
	OTHER
}
