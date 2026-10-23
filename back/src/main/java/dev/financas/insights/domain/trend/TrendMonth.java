package dev.financas.insights.domain.trend;

import java.math.BigDecimal;
import java.time.YearMonth;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.month.Totals;
import org.jspecify.annotations.Nullable;

/**
 * Um mês da janela, com os números do Mês. Sem cobertura, os valores são nulos.
 *
 * @param left       "Sobrou": entradas − gasto
 * @param inProgress o mês de hoje, ainda em andamento: não se compara com meses inteiros
 */
public record TrendMonth(YearMonth period, CoverageLevel coverage, boolean inProgress,
		@Nullable Totals spent, @Nullable BigDecimal income, @Nullable BigDecimal left, int pendingCount, int provisionalCount) {
}
