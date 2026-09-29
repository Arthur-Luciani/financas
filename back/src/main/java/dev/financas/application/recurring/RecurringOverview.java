package dev.financas.application.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import dev.financas.domain.recurring.RecurringPayment;

/**
 * Os recorrentes vistos a partir de um mes.
 *
 * @param period     mes de referencia
 * @param months     meses importados considerados na deteccao (ate 6, terminando em
 *                   {@code period})
 * @param items      recorrentes ativos, do maior valor tipico para o menor
 * @param ignored    detectados, mas marcados como "nao e recorrente"
 * @param committed  soma dos valores tipicos: quanto de todo mes ja esta comprometido
 * @param dailySpent gasto do dia a dia no mes (para a proporcao)
 */
public record RecurringOverview(YearMonth period, List<YearMonth> months, List<Item> items,
		List<RecurringPayment> ignored, BigDecimal committed, BigDecimal dailySpent) {

	/**
	 * @param paidAmount quanto saiu no mes de referencia (positivo); nulo se nao apareceu
	 * @param paidOn     quando saiu no mes de referencia; nulo se nao apareceu
	 */
	public record Item(RecurringPayment payment, BigDecimal paidAmount, LocalDate paidOn) {
	}
}
