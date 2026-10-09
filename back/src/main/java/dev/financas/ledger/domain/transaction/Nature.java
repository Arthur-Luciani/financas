package dev.financas.ledger.domain.transaction;

/**
 * A natureza da operação, derivada das classes das contas (ADR-0014, item 5). Nunca é guardada.
 */
public enum Nature {
	/** Ativo ou passivo → despesa. */
	EXPENSE,
	/** Receita → ativo. */
	INCOME,
	/** Ativo → ativo (inclusive para "Contas próprias não acompanhadas"). */
	TRANSFER,
	/** Ativo → passivo: pagamento de fatura ou de dívida. */
	DEBT_PAYMENT,
	/** Entrada numa categoria de gasto: abate o gasto da categoria. */
	REFUND,
	/** A mesma conta, somando zero (o Pix devolvido com o original). */
	REVERSAL,
	/** Patrimônio ↔ ativo: saldo inicial ou ajuste. */
	ADJUSTMENT,
	/** Algo ↔ "A classificar". */
	PENDING
}
