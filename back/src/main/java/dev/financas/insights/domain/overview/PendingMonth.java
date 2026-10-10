package dev.financas.insights.domain.overview;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Um mês com transações a revisar.
 *
 * @param count   quantas estão em "A classificar"
 * @param outflow quanto saiu nelas (positivo)
 */
public record PendingMonth(YearMonth period, int count, BigDecimal outflow) {
}
