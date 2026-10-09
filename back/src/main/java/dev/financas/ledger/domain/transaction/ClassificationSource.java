package dev.financas.ledger.domain.transaction;

/** Quem classificou a transação (ADR-0002): o app, uma regra ou o usuário. */
public enum ClassificationSource {
	AUTO, RULE,
	/** Nunca é sobrescrito por regra. */
	MANUAL
}
