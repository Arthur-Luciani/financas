package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import dev.financas.application.transaction.MonthSummary;
import dev.financas.domain.rule.Classifier;

/** DTO de saida de {@code GET /api/transactions/summary}. */
public record MonthSummaryResponse(YearMonth period, BigDecimal spent, BigDecimal spentWithoutExtraordinary,
		BigDecimal income, BigDecimal balance, int pendingCount, List<CategoryGroup> categories,
		List<TransactionResponse> incomes) {

	/**
	 * Categoria de topo; o total e a soma das {@code parts}.
	 *
	 * @param categoryId nulo no grupo "Sem categoria"
	 */
	public record CategoryGroup(Long categoryId, String name, BigDecimal total, BigDecimal totalWithoutExtraordinary,
			List<Part> parts) {
	}

	/**
	 * Subcategoria dentro do grupo.
	 *
	 * @param subcategoryId nulo na parte "geral" (categorizado so na categoria de topo)
	 */
	public record Part(Long subcategoryId, String name, BigDecimal total, BigDecimal totalWithoutExtraordinary,
			List<TransactionResponse> transactions) {
	}

	public static MonthSummaryResponse from(MonthSummary summary, Classifier book) {
		return new MonthSummaryResponse(summary.period(), summary.spent(), summary.spentWithoutExtraordinary(),
				summary.income(), summary.balance(), summary.pendingCount(),
				summary.categories().stream().map(g -> group(g, book)).toList(),
				summary.incomes().stream().map(t -> TransactionResponse.from(t, book)).toList());
	}

	private static CategoryGroup group(MonthSummary.CategorySpending g, Classifier book) {
		return new CategoryGroup(g.category() == null ? null : g.category().id(),
				g.category() == null ? "Sem categoria" : g.category().name(), g.totals().total(),
				g.totals().totalWithoutExtraordinary(), g.parts().stream().map(p -> part(p, book)).toList());
	}

	private static Part part(MonthSummary.Part p, Classifier book) {
		return new Part(p.subcategory() == null ? null : p.subcategory().id(),
				p.subcategory() == null ? "Geral" : p.subcategory().name(), p.totals().total(),
				p.totals().totalWithoutExtraordinary(),
				p.transactions().stream().map(t -> TransactionResponse.from(t, book)).toList());
	}
}
