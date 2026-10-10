package dev.financas.insights.domain.trend;

import java.math.BigDecimal;
import java.time.YearMonth;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.month.Totals;

/**
 * Um mês da janela, com os números do Mês. Sem cobertura, os valores são nulos.
 *
 * @param left "Sobrou": entradas − gasto
 */
public record TrendMonth(YearMonth period, CoverageLevel coverage, Totals spent, BigDecimal income,
		BigDecimal left, int pendingCount, int provisionalCount) {
}
