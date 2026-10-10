package dev.financas.insights.domain.trend;

import java.util.Collections;
import java.util.List;

import dev.financas.insights.domain.month.Totals;

/**
 * Uma parte da categoria (subcategoria ou "geral") mês a mês.
 *
 * @param accountId a subcategoria; nulo para "geral"
 * @param values    um por mês da janela: nulo sem cobertura, zero coberto sem gasto
 */
public record PartTrend(Long accountId, List<Totals> values, Comparison total, Comparison dayToDay) {

	public PartTrend {
		values = Collections.unmodifiableList(new java.util.ArrayList<>(values));
	}
}
