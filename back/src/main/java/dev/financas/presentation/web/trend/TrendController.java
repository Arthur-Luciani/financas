package dev.financas.presentation.web.trend;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.transaction.MonthSummary.Totals;
import dev.financas.application.trend.GetTrendsUseCase;
import dev.financas.application.trend.Trends;

/** Adapter HTTP das tendencias (ADR-0013). */
@RestController
@RequestMapping("/api/trends")
public class TrendController {

	private final GetTrendsUseCase getTrendsUseCase;

	public TrendController(GetTrendsUseCase getTrendsUseCase) {
		this.getTrendsUseCase = getTrendsUseCase;
	}

	/** {@code GET /api/trends?to=2026-08&months=6}; sem {@code to}, o ultimo mes importado. */
	@GetMapping
	public TrendsResponse get(@RequestParam(required = false) YearMonth to,
			@RequestParam(defaultValue = "6") int months) {
		return TrendsResponse.from(getTrendsUseCase.execute(to, months));
	}

	/**
	 * Valores sempre com e sem extraordinarios: o front troca a visao sem chamar de novo.
	 *
	 * @param months     os meses da janela, do mais antigo ao mais novo
	 * @param categories por categoria de topo; "Sem categoria" ({@code categoryId} nulo) por
	 *                   ultimo
	 */
	public record TrendsResponse(YearMonth to, List<MonthResponse> months, List<CategoryResponse> categories) {

		static TrendsResponse from(Trends t) {
			return new TrendsResponse(t.to(), t.months().stream().map(MonthResponse::from).toList(),
					t.categories().stream().map(CategoryResponse::from).toList());
		}
	}

	/**
	 * @param imported     tem extrato; sem ele, fica fora das medias
	 * @param pendingCount transacoes sem categoria (o mes esta incompleto)
	 */
	public record MonthResponse(YearMonth period, boolean imported, int pendingCount, Amount spent,
			BigDecimal income) {

		static MonthResponse from(Trends.Month m) {
			return new MonthResponse(m.period(), m.imported(), m.pendingCount(),
					new Amount(m.spent(), m.spentWithoutExtraordinary()), m.income());
		}
	}

	/**
	 * @param values um por mes da janela; nulo no mes sem extrato
	 * @param parts  subcategorias; {@code subcategoryId} nulo e a parte "geral"
	 * @param payees do maior gasto na janela para o menor
	 */
	public record CategoryResponse(Long categoryId, String name, List<Amount> values, List<PartResponse> parts,
			List<PayeeResponse> payees) {

		static CategoryResponse from(Trends.CategoryTrend c) {
			return new CategoryResponse(c.category() == null ? null : c.category().id(),
					c.category() == null ? "Sem categoria" : c.category().name(), amounts(c.values()),
					c.parts()
						.stream()
						.map(p -> new PartResponse(p.subcategory() == null ? null : p.subcategory().id(),
								p.subcategory() == null ? "Geral" : p.subcategory().name(), amounts(p.values())))
						.toList(),
					c.payees()
						.stream()
						.map(p -> new PayeeResponse(p.payeeId(), p.name(), Amount.of(p.total()), p.months()))
						.toList());
		}
	}

	public record PartResponse(Long subcategoryId, String name, List<Amount> values) {
	}

	/** @param months em quantos meses da janela apareceu */
	public record PayeeResponse(Long payeeId, String name, Amount total, int months) {
	}

	/**
	 * Um gasto (positivo).
	 *
	 * @param total com extraordinarios
	 * @param daily do dia a dia, sem extraordinarios
	 */
	public record Amount(BigDecimal total, BigDecimal daily) {

		static Amount of(Totals t) {
			return t == null ? null : new Amount(t.total(), t.totalWithoutExtraordinary());
		}
	}

	private static List<Amount> amounts(List<Totals> values) {
		// List.stream().map(...).toList() aceita nulos (mes sem extrato)
		return values.stream().map(Amount::of).toList();
	}
}
