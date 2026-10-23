package dev.financas.insights.domain.trend;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.ledger.domain.Money;
import org.jspecify.annotations.Nullable;

/**
 * O último mês da janela contra a média dos anteriores (porte do {@code compare} do v0, ADR-0013,
 * item 4). A média é só dos meses cobertos por inteiro (ADR-0019): sem cobertura ou com cobertura
 * parcial, o mês fica de fora; coberto e sem gasto, conta zero.
 *
 * @param last       o último mês; nulo se ele não tem cobertura
 * @param average    a média dos anteriores; nula sem nenhum
 * @param baseMonths quantos meses entraram na média
 * @param diff       último − média; nulo sem um dos dois
 * @param change     diff / média (fração); nula sem média positiva
 * @param isNew      só aparece no último mês (antes, zero em todos os meses da média)
 * @param relevant   diferença grande o bastante para virar destaque: pelo menos
 *                   {@value #RELEVANT_PERCENT}% e R$ {@value #RELEVANT_AMOUNT}; nunca no mês em
 *                   andamento (meio mês contra meses inteiros não é queda)
 */
public record Comparison(@Nullable BigDecimal last, @Nullable BigDecimal average, int baseMonths, @Nullable BigDecimal diff, @Nullable BigDecimal change,
		boolean isNew, boolean relevant) {

	static final int RELEVANT_PERCENT = 20;

	static final int RELEVANT_AMOUNT = 50;

	private static final BigDecimal RELEVANT_SHARE = BigDecimal.valueOf(RELEVANT_PERCENT).movePointLeft(2);

	/**
	 * Compara os meses de uma janela.
	 *
	 * @param values   um por mês da janela, em ordem (nulo sem cobertura)
	 * @param coverage a cobertura de cada mês, na mesma ordem
	 */
	public static Comparison of(List<BigDecimal> values, List<CoverageLevel> coverage) {
		return of(values, coverage, false);
	}

	/**
	 * Compara os meses de uma janela, marcando se o último ainda está em andamento.
	 *
	 * @param lastInProgress o último mês é o de hoje, ainda em andamento
	 */
	public static Comparison of(List<BigDecimal> values, List<CoverageLevel> coverage, boolean lastInProgress) {
		if (values.size() != coverage.size()) {
			throw new IllegalArgumentException("Um valor e uma cobertura por mês");
		}
		if (values.isEmpty()) {
			return new Comparison(null, null, 0, null, null, false, false);
		}
		BigDecimal last = values.getLast();
		BigDecimal sum = Money.ZERO;
		int base = 0;
		for (int i = 0; i < values.size() - 1; i++) {
			if (coverage.get(i) == CoverageLevel.COVERED && values.get(i) != null) {
				sum = sum.add(values.get(i));
				base++;
			}
		}
		BigDecimal average = base == 0 ? null : sum.divide(BigDecimal.valueOf(base), Money.SCALE, RoundingMode.HALF_UP);
		BigDecimal diff = last == null || average == null ? null : last.subtract(average);
		BigDecimal change = diff == null || average.signum() <= 0 ? null : diff.divide(average, 4, RoundingMode.HALF_UP);
		boolean isNew = last != null && last.signum() > 0 && average != null && average.signum() == 0;
		boolean relevant = !lastInProgress && diff != null && diff.abs().compareTo(BigDecimal.valueOf(RELEVANT_AMOUNT)) >= 0
				&& (isNew || (change != null && change.abs().compareTo(RELEVANT_SHARE) >= 0));
		return new Comparison(last, average, base, diff, change, isNew, relevant);
	}
}
