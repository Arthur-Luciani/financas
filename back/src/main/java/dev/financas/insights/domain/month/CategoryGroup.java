package dev.financas.insights.domain.month;

import java.util.List;

/**
 * Uma categoria de topo no Mês. O total é a soma das partes (ADR-0003, item 2): cada lançamento de
 * contrapartida está em exatamente uma parte.
 *
 * @param accountId a categoria de topo; nulo para "Sem categoria"
 * @param parts     do maior para o menor
 */
public record CategoryGroup(Long accountId, Totals totals, List<Part> parts) {

	public CategoryGroup {
		parts = List.copyOf(parts);
	}
}
