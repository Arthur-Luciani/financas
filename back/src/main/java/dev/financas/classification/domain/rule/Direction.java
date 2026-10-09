package dev.financas.classification.domain.rule;

import dev.financas.ledger.domain.transaction.Entry;

/**
 * Entrada ou saída do lançamento de fato, pelo sinal do livro: negativo é dinheiro saindo (na
 * corrente, saída; no cartão, compra). Gravado no banco pelo nome.
 */
public enum Direction {
	IN, OUT;

	public static Direction of(Entry fact) {
		return fact.amount().signum() < 0 ? OUT : IN;
	}
}
