package dev.financas.insights.domain.overview;

import java.time.YearMonth;

import dev.financas.insights.domain.coverage.CoverageLevel;

/** Um mês que existe, com quanto dele está conferido. */
public record MonthStatus(YearMonth period, CoverageLevel coverage) {
}
