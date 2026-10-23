package dev.financas.insights.domain.trend;

import java.util.Collections;
import java.util.List;

import dev.financas.insights.domain.month.Totals;
import org.jspecify.annotations.Nullable;

/**
 * Uma categoria de topo mês a mês (ADR-0013, item 4), com a comparação do último mês nas duas visões.
 *
 * @param accountId a categoria; nulo para "Sem categoria"
 * @param values    um por mês da janela: nulo sem cobertura, zero coberto sem gasto
 * @param parts     as subcategorias e "geral", do maior para o menor
 * @param payees    os que mais pesam na janela (até cinco)
 */
public record CategoryTrend(@Nullable Long accountId, List<@Nullable Totals> values, Comparison total, Comparison dayToDay,
		List<PartTrend> parts, List<PayeeTrend> payees) {

	public CategoryTrend {
		values = Collections.unmodifiableList(new java.util.ArrayList<>(values));
		parts = List.copyOf(parts);
		payees = List.copyOf(payees);
	}
}
