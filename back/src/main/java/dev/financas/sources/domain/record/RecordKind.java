package dev.financas.sources.domain.record;

/** O que um registro de origem guarda. Gravado no banco pelo nome: nunca renomeie. */
public enum RecordKind {
	/** Uma conta, com o saldo do retrato: a origem da âncora. */
	ACCOUNT,
	/** Uma transação: a origem de um lançamento de fato. */
	TRANSACTION
}
