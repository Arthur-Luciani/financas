package dev.financas.ledger.domain.account;

/**
 * As contas de que o próprio Livro precisa (ADR-0014, itens 2, 4, 7 e 12). Existem uma vez cada; a
 * posição é a ordem deste enum (nunca reordene: a migração gravou).
 */
public enum SystemAccount {

	/** Contrapartida de toda transação ainda não classificada (pendente, ADR-0014, item 4). */
	SUSPENSE("A classificar", AccountType.SYSTEM, AccountClass.EQUITY),
	/** Contrapartida do saldo de abertura de uma conta (o {@code pad} do Beancount). */
	OPENING_BALANCE("Saldo inicial", AccountType.SYSTEM, AccountClass.EQUITY),
	/** Destino das transferências para contas suas sem conta específica (a regra do favorecido para uma conta sua). */
	OWN_UNTRACKED("Contas próprias não acompanhadas", AccountType.OWN_UNTRACKED, AccountClass.ASSET),
	/** Categoria de receita das entradas sem regra (o automático da classificação, ADR-0014, item 12). */
	INCOME("Receitas", AccountType.CATEGORY, AccountClass.INCOME),
	/** Categoria de receita dos rendimentos da conta (meio {@code YIELD}). */
	YIELD("Rendimentos", AccountType.CATEGORY, AccountClass.INCOME);

	private final String label;

	private final AccountType type;

	private final AccountClass klass;

	SystemAccount(String label, AccountType type, AccountClass klass) {
		this.label = label;
		this.type = type;
		this.klass = klass;
	}

	public String label() {
		return label;
	}

	public AccountType type() {
		return type;
	}

	public AccountClass klass() {
		return klass;
	}
}
