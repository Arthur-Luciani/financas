package dev.financas.insights.web.trend;

import java.time.YearMonth;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.trend.GetTrendsUseCase;
import dev.financas.insights.domain.trend.CategoryTrend;
import dev.financas.insights.domain.trend.TrendMonth;
import dev.financas.insights.domain.trend.Trends;

/** As Tendências: o gasto numa janela de meses, com a média e a variação nas duas visões. */
@RestController
class TrendController {

	private final GetTrendsUseCase trends;

	TrendController(GetTrendsUseCase trends) {
		this.trends = trends;
	}

	/**
	 * @param to     o último mês da janela; sem ele, o último mês com dado
	 * @param months de 1 a 12
	 */
	@GetMapping("/api/trends")
	TrendsResponse trends(@RequestParam(required = false) YearMonth to, @RequestParam(defaultValue = "6") int months) {
		return TrendsResponse.of(trends.trends(to, months));
	}

	/** @param to o último mês da janela; nulo se nenhum mês tem dado */
	record TrendsResponse(@Nullable YearMonth to, List<TrendMonth> months, List<CategoryTrend> categories) {

		static TrendsResponse of(Trends trends) {
			return new TrendsResponse(trends.months().isEmpty() ? null : trends.months().getLast().period(),
					trends.months(), trends.categories());
		}
	}
}
