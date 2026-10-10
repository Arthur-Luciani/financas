package dev.financas.insights.domain.month;

import java.util.List;

/**
 * Uma parte de uma categoria de topo: uma subcategoria, ou o que foi classificado na própria
 * categoria ("geral").
 *
 * @param accountId a subcategoria; nulo para a parte "geral" (e para "Sem categoria")
 * @param lines     por data
 */
public record Part(Long accountId, Totals totals, List<MonthLine> lines) {

	public Part {
		lines = List.copyOf(lines);
	}
}
