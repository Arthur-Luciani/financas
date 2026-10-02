package dev.financas.application.history;

/** O que originou um lote do historico (ADR-0010). */
public enum ChangeCause {
	/** importar um extrato (inclui a categorizacao automatica dele) */
	IMPORT,
	/** a categorizacao automatica na subida do app */
	STARTUP,
	/** uma decisao na revisao */
	REVIEW,
	/** uma correcao na gaveta (categoria, nome, regra) */
	DRAWER,
	/** anotacoes */
	NOTES,
	/** a tela Favorecidos */
	PAYEE,
	/** desfazer */
	UNDO,
	/** reler um extrato com o leitor atual (muda fatos) */
	REPROCESS
}
