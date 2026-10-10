package dev.financas.insights.domain.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Um recorrente visto do mês de referência.
 *
 * @param paidAmount quanto saiu no mês (positivo); nulo se não apareceu
 * @param paidOn     quando saiu no mês (a última vez); nulo se não apareceu
 */
public record RecurringItem(RecurringPayment payment, BigDecimal paidAmount, LocalDate paidOn) {
}
