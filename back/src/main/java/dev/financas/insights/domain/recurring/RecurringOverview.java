package dev.financas.insights.domain.recurring;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.domain.Money;

/**
 * Os recorrentes vistos de um mês (porte do {@code GetRecurringUseCase} do v0, ADR-0007): detectados
 * a cada consulta, sem nada gravado além dos dispensados ("não é recorrente").
 *
 * @param period     o mês de referência
 * @param months     os meses considerados (até {@value #WINDOW} com dado, terminando no de referência)
 * @param items      os recorrentes, do maior valor típico para o menor
 * @param dismissed  os detectados que o usuário disse que não são recorrentes
 * @param committed  a soma dos valores típicos: quanto de todo mês já está comprometido
 * @param dailySpent o gasto do dia a dia no mês (para a proporção); não soma de novo no total
 */
public record RecurringOverview(YearMonth period, List<YearMonth> months, List<RecurringItem> items,
		List<RecurringPayment> dismissed, BigDecimal committed, BigDecimal dailySpent) {

	/** Quantos meses com dado a detecção olha. */
	public static final int WINDOW = 6;

	public RecurringOverview {
		months = List.copyOf(months);
		items = List.copyOf(items);
		dismissed = List.copyOf(dismissed);
	}

	/** Os últimos {@value #WINDOW} meses com dado até a referência, em ordem. */
	public static List<YearMonth> window(YearMonth reference, MonthCoverage coverage) {
		List<YearMonth> withData = coverage.months()
			.stream()
			.filter(month -> !month.isAfter(reference) && coverage.hasData(month))
			.toList();
		return withData.subList(Math.max(0, withData.size() - WINDOW), withData.size());
	}

	/**
	 * Monta a visão das recorrentes numa janela de meses.
	 *
	 * @param dismissedKeys os grupos que o usuário disse que não são recorrentes
	 */
	public static RecurringOverview of(YearMonth reference, List<YearMonth> window,
			Collection<RecurringCandidate> candidates, Set<String> dismissedKeys, BigDecimal dailySpent) {
		List<RecurringItem> items = new ArrayList<>();
		List<RecurringPayment> dismissed = new ArrayList<>();
		for (RecurringPayment payment : RecurringDetector.detect(candidates, window)) {
			if (dismissedKeys.contains(payment.groupKey())) {
				dismissed.add(payment);
				continue;
			}
			List<RecurringCandidate> inReference = payment.occurrences()
				.stream()
				.filter(occurrence -> YearMonth.from(occurrence.date()).equals(reference))
				.toList();
			items.add(new RecurringItem(payment,
					inReference.isEmpty() ? null
							: inReference.stream().map(RecurringCandidate::amount).reduce(Money.ZERO, BigDecimal::add),
					inReference.isEmpty() ? null : inReference.getLast().date()));
		}
		BigDecimal committed = items.stream()
			.map(item -> item.payment().typicalAmount())
			.reduce(Money.ZERO, BigDecimal::add);
		return new RecurringOverview(reference, window, items, dismissed, committed, dailySpent);
	}
}
