package dev.financas.ledger.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Dinheiro no Livro: {@link BigDecimal} com duas casas, nunca ponto flutuante. */
public final class Money {

	public static final int SCALE = 2;

	public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

	private Money() {
	}

	/** O valor com duas casas; recusa o que teria de ser arredondado. */
	public static BigDecimal of(BigDecimal amount) {
		Objects.requireNonNull(amount, "amount must not be null");
		try {
			return amount.setScale(SCALE, RoundingMode.UNNECESSARY);
		}
		catch (ArithmeticException e) {
			throw new IllegalArgumentException("Valor com mais de duas casas decimais: " + amount.toPlainString());
		}
	}
}
