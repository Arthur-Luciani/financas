package dev.financas.insights.domain.month;

import java.math.BigDecimal;

import dev.financas.ledger.domain.Money;

/**
 * Um total nas duas visões do Mês (ADR-0013, item 2).
 *
 * @param total    com os extraordinários
 * @param dayToDay o dia a dia, sem os extraordinários
 */
public record Totals(BigDecimal total, BigDecimal dayToDay) {

	public static final Totals ZERO = new Totals(Money.ZERO, Money.ZERO);

	public Totals {
		total = Money.of(total);
		dayToDay = Money.of(dayToDay);
	}

	public Totals plus(Totals other) {
		return new Totals(total.add(other.total), dayToDay.add(other.dayToDay));
	}

	/** Mais um valor: o extraordinário fica fora do dia a dia. */
	public Totals plus(BigDecimal amount, boolean extraordinary) {
		return new Totals(total.add(amount), extraordinary ? dayToDay : dayToDay.add(amount));
	}
}
