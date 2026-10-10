package dev.financas.insights.web.month;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.month.GetMonthUseCase;
import dev.financas.insights.application.month.GetMonthUseCase.MonthView;
import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.month.CategoryGroup;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.insights.domain.month.Totals;

/** O Mês: "para onde foi" o dinheiro, pela data da operação. */
@RestController
class MonthController {

	private final GetMonthUseCase month;

	MonthController(GetMonthUseCase month) {
		this.month = month;
	}

	@GetMapping("/api/month/{period}")
	MonthResponse month(@PathVariable YearMonth period) {
		return MonthResponse.of(month.month(period));
	}

	/**
	 * O resumo do mês. Gasto e entradas positivos (o reembolso, negativo, abate o gasto).
	 *
	 * @param coverage quanto do mês tem lançamentos conferidos
	 * @param left     "Sobrou": entradas − gasto
	 */
	record MonthResponse(YearMonth period, CoverageLevel coverage, Totals spent, BigDecimal income, BigDecimal left,
			int pendingCount, int provisionalCount, List<CategoryGroup> spending, List<CategoryGroup> incomes) {

		static MonthResponse of(MonthView view) {
			MonthSummary summary = view.summary();
			return new MonthResponse(summary.period(), view.coverage(), summary.spent(), summary.income(),
					summary.left(), summary.pendingCount(), summary.provisionalCount(), summary.spending(),
					summary.incomes());
		}
	}
}
