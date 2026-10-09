package dev.financas.ledger.domain.account;

import java.math.BigDecimal;

/**
 * As cinco classes de conta (ADR-0014, item 1). Todo valor do Livro está no sinal do livro: ativo
 * e despesa crescem no positivo; passivo, receita e patrimônio, no negativo. Não há campo
 * débito/crédito: o sinal basta.
 */
public enum AccountClass {

	ASSET(1, "ativo"), LIABILITY(-1, "passivo"), EXPENSE(1, "despesa"), INCOME(-1, "receita"),
	EQUITY(-1, "patrimônio");

	private final int normalSign;

	private final String label;

	AccountClass(int normalSign, String label) {
		this.normalSign = normalSign;
		this.label = label;
	}

	/** O nome da classe nas mensagens. */
	public String label() {
		return label;
	}

	/** +1 se a classe cresce no positivo, −1 se cresce no negativo. */
	public int normalSign() {
		return normalSign;
	}

	/**
	 * O valor no sinal da classe, como as telas mostram (o <i>normal balance</i>): a dívida do
	 * cartão, negativa no livro, aparece positiva.
	 */
	public BigDecimal toNormal(BigDecimal ledgerAmount) {
		return normalSign > 0 ? ledgerAmount : ledgerAmount.negate();
	}
}
