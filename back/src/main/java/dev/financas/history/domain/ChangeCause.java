package dev.financas.history.domain;

/**
 * O que originou um lote (ADR-0010, ADR-0016). As decisões se desfazem; o que vem de uma fonte
 * (âncora de saldo; na R4, a sincronização) fica no histórico, mas não se desfaz.
 */
public enum ChangeCause {

	/** Uma decisão numa transação: lançar à mão, classificar, dividir, juntar, separar, nome… */
	TRANSACTION("Transação", true),
	/** O cadastro de contas e categorias. */
	ACCOUNTS("Contas e categorias", true),
	/** Uma âncora de saldo e o saldo de abertura que ela recalcula: fato, não decisão. */
	ANCHOR("Âncora de saldo", false),
	/** Desfazer (ou refazer) outro lote. */
	UNDO("Desfazer", true);

	private final String label;

	private final boolean undoable;

	ChangeCause(String label, boolean undoable) {
		this.label = label;
		this.undoable = undoable;
	}

	/** O resumo do lote quando o caso de uso não descreve outro. */
	public String label() {
		return label;
	}

	/** Um lote desta causa pode ser desfeito? */
	public boolean undoable() {
		return undoable;
	}
}
