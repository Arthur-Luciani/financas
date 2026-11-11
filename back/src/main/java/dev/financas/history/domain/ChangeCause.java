package dev.financas.history.domain;

/**
 * O que originou uma alteração (ADR-0010, ADR-0016). Gravado no banco pelo nome: nunca renomeie. As
 * decisões se desfazem; o que vem de uma fonte
 * (âncora de saldo, sincronização) fica no histórico, mas não se desfaz.
 */
public enum ChangeCause {

	/** Uma decisão numa transação: lançar à mão, classificar, dividir, juntar, separar, nome… */
	TRANSACTION("Transação", true),
	/** O cadastro de contas e categorias. */
	ACCOUNTS("Contas e categorias", true),
	/** A revisão das pendentes (classificar, "lembrar" para o favorecido ou pelo valor). */
	REVIEW("Revisão", true),
	/** O cadastro de regras e a correção que cria ou edita uma regra. */
	RULES("Regras", true),
	/** O cadastro de favorecidos (apelido, a conta dele, juntar e separar). */
	PAYEES("Favorecidos", true),
	/** Uma âncora de saldo e o saldo de abertura que ela recalcula: fato, não decisão. */
	ANCHOR("Âncora de saldo", false),
	/**
	 * Uma sincronização com uma fonte (R4): as transações que chegaram, as revisões e remoções de
	 * fatos e as âncoras. Fato, não decisão; a classificação que o fim da alteração faz entra junto.
	 */
	SYNC("Sincronização", false),
	/**
	 * A migração do cadastro do app antigo (R7): categorias, favorecidos e regras, numa alteração só, que se
	 * desfaz inteiro.
	 */
	MIGRATION("Migração do app antigo", true),
	/**
	 * O cadastro da demonstração (D2, ADR-0024): categorias, favorecidos e regras fictícios, numa alteração só, que se
	 * desfaz inteiro (as transações voltam para "A classificar").
	 */
	DEMO("Dados da demonstração", true),
	/**
	 * O nome que o pedido do email dá a transações sem nome (ADR-0042): uma alteração por transação, que se desfaz. A busca em
	 * si é fato externo e não passa por alteração.
	 */
	ORDERS("Pedidos do email", true),
	/** Desfazer (ou refazer) outra alteração. */
	UNDO("Desfazer", true);

	private final String label;

	private final boolean undoable;

	ChangeCause(String label, boolean undoable) {
		this.label = label;
		this.undoable = undoable;
	}

	/** O resumo da alteração quando o caso de uso não descreve outro. */
	public String label() {
		return label;
	}

	/** Uma alteração desta causa pode ser desfeita? */
	public boolean undoable() {
		return undoable;
	}
}
