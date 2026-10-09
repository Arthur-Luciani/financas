package dev.financas.ledger.domain.balance;

/** Que lançamentos entram no saldo (ADR-0014, item 10). Removidos nunca entram. */
public enum BalanceMode {
	/** Só os efetivados. */
	POSTED,
	/** Efetivados e pendentes. */
	WITH_PENDING
}
