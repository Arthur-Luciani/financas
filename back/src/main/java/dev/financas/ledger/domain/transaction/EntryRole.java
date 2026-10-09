package dev.financas.ledger.domain.transaction;

/** Fato ou decisão (ADR-0014, item 3). */
public enum EntryRole {

	/** Numa conta acompanhada, como a fonte informou; só muda por revisão vinda da fonte. */
	FACT,
	/** Para onde o dinheiro foi ou de onde veio: decisão do usuário ou do app. */
	COUNTER
}
