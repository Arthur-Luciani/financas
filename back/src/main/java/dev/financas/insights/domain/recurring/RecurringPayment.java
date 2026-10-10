package dev.financas.insights.domain.recurring;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Um gasto que se repete todo mês.
 *
 * @param groupKey      o que se repete (ver {@link RecurringCandidate#groupKey()})
 * @param latest        a ocorrência mais recente (nome, transação)
 * @param typicalAmount o valor típico por mês (positivo): a mediana dos meses
 * @param months        os meses em que apareceu, em ordem
 * @param occurrences   todas as ocorrências, por data
 * @param confident     falso com só {@value RecurringDetector#MIN_MONTHS} meses ("provável")
 */
public record RecurringPayment(String groupKey, RecurringCandidate latest, BigDecimal typicalAmount,
		List<YearMonth> months, List<RecurringCandidate> occurrences, boolean confident) {

	public RecurringPayment {
		months = List.copyOf(months);
		occurrences = List.copyOf(occurrences);
	}
}
