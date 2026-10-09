package dev.financas.ledger.domain.transaction;

/**
 * O meio do lançamento de fato (ADR-0014, item 5), traduzido pela fonte. O código original fica
 * no registro de origem.
 */
public enum Channel {
	PIX, TED, BOLETO, DEBIT, CREDIT,
	/** Tarifa do banco. */
	FEE,
	/** Rendimento. */
	YIELD,
	WITHDRAWAL, DEPOSIT, OTHER
}
