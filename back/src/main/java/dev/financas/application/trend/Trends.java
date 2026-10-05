package dev.financas.application.trend;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import dev.financas.application.transaction.MonthSummary.Totals;
import dev.financas.domain.category.Category;

/**
 * O gasto numa janela de meses (ADR-0013). Cada lista de valores tem um item por mes da
 * janela, na ordem de {@link #months}: nulo no mes sem extrato, zero no mes com extrato e
 * sem gasto ali.
 *
 * @param to         o ultimo mes da janela
 * @param months     os meses da janela, do mais antigo ao mais novo
 * @param categories por categoria de topo, do maior gasto na janela para o menor (com
 *                   extraordinarios); "Sem categoria" ({@code category == null}) por ultimo
 */
public record Trends(YearMonth to, List<Month> months, List<CategoryTrend> categories) {

	/**
	 * @param imported     tem extrato; sem ele, os valores sao zero e ficam fora das medias
	 * @param pendingCount transacoes ainda sem categoria (o mes esta incompleto)
	 */
	public record Month(YearMonth period, boolean imported, int pendingCount, BigDecimal spent,
			BigDecimal spentWithoutExtraordinary, BigDecimal income) {
	}

	/**
	 * @param category nula para "Sem categoria"
	 * @param values   o gasto de cada mes
	 * @param parts    uma por subcategoria usada na janela e uma "geral"
	 *                 ({@code subcategory == null}) para o que esta so na categoria de topo
	 * @param payees   os favorecidos, do maior gasto na janela para o menor
	 */
	public record CategoryTrend(Category category, List<Totals> values, List<PartTrend> parts,
			List<PayeeTrend> payees) {
	}

	/** @param subcategory nula para a parte "geral" */
	public record PartTrend(Category subcategory, List<Totals> values) {
	}

	/**
	 * Um favorecido na janela: o cadastrado, senao o nome do extrato.
	 *
	 * @param payeeId nulo sem cadastro
	 * @param name    o apelido ou o nome do extrato
	 * @param total   o gasto na janela
	 * @param months  em quantos meses apareceu
	 */
	public record PayeeTrend(Long payeeId, String name, Totals total, int months) {
	}
}
