package dev.financas.insights.domain.trend;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.insights.domain.month.CategoryGroup;
import dev.financas.insights.domain.month.MonthLine;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.insights.domain.month.Part;
import dev.financas.insights.domain.month.Totals;
import dev.financas.ledger.domain.Money;

/**
 * O gasto numa janela de meses (ADR-0013). Cada mês é o resumo do Mês ({@link MonthSummary}), então os
 * números são sempre os mesmos das duas telas. O mês sem cobertura fica nulo e fora das médias, como o
 * mês sem extrato do v0 (ADR-0014, item 11); o parcial aparece, mas também fica fora das médias
 * (ADR-0019).
 *
 * @param months     os meses da janela, em ordem
 * @param categories as categorias de topo, do maior gasto na janela para o menor; "Sem categoria" por
 *                   último
 */
public record Trends(List<TrendMonth> months, List<CategoryTrend> categories) {

	/** O maior número de meses numa janela. */
	public static final int MAX_MONTHS = 12;

	/** Quantos favorecidos abrem cada categoria. */
	static final int TOP_PAYEES = 5;

	private static final Comparator<Totals> BY_TOTAL_DESC = Comparator.comparing(Totals::total).reversed();

	public Trends {
		months = List.copyOf(months);
		categories = List.copyOf(categories);
	}

	/**
	 * A janela: {@code months} meses terminando em {@code to}, sem começar antes do primeiro mês com
	 * dado.
	 *
	 * @param to o último mês; nulo para o último mês fechado com dado (o corrente só se for o único)
	 * @return vazia se nenhum mês tem dado
	 */
	public static List<YearMonth> window(YearMonth to, int months, MonthCoverage coverage) {
		if (months < 1 || months > MAX_MONTHS) {
			throw new IllegalArgumentException("A janela vai de 1 a " + MAX_MONTHS + " meses");
		}
		if (coverage.first().isEmpty()) {
			return List.of();
		}
		YearMonth first = coverage.first().orElseThrow();
		YearMonth end = to != null ? to : coverage.last().orElseThrow();
		if (to == null && end.equals(coverage.current()) && first.isBefore(end)) {
			end = end.minusMonths(1);
		}
		YearMonth start = end.minusMonths(months - 1L);
		if (start.isBefore(first)) {
			start = first.isAfter(end) ? end : first;
		}
		List<YearMonth> window = new ArrayList<>();
		for (YearMonth month = start; !month.isAfter(end); month = month.plusMonths(1)) {
			window.add(month);
		}
		return window;
	}

	/**
	 * Monta as tendências de uma janela de meses.
	 *
	 * @param summaries o resumo de cada mês com dado (o que falta é um mês sem transações)
	 * @param payees    quem recebeu cada transação; sem ele, o nome da linha
	 */
	public static Trends of(List<YearMonth> window, MonthCoverage coverage, Map<YearMonth, MonthSummary> summaries,
			Map<Long, PayeeKey> payees) {
		List<CoverageLevel> levels = window.stream().map(coverage::of).toList();
		boolean lastInProgress = !window.isEmpty() && window.getLast().equals(coverage.current());
		int coveredMonths = (int) levels.stream().filter(level -> level == CoverageLevel.COVERED).count();
		List<TrendMonth> months = new ArrayList<>();
		Map<Long, CategoryAcc> categories = new LinkedHashMap<>();
		for (int i = 0; i < window.size(); i++) {
			YearMonth period = window.get(i);
			if (levels.get(i) == CoverageLevel.NONE) {
				months.add(new TrendMonth(period, CoverageLevel.NONE, period.equals(coverage.current()), null, null,
						null, 0, 0));
				continue;
			}
			MonthSummary summary = summaries.getOrDefault(period, MonthSummary.of(period, List.of(), List.of(), Map.of()));
			months.add(new TrendMonth(period, levels.get(i), period.equals(coverage.current()), summary.spent(),
					summary.income(), summary.left(), summary.pendingCount(), summary.provisionalCount()));
			for (CategoryGroup group : summary.spending()) {
				CategoryAcc acc = categories.computeIfAbsent(group.accountId(), id -> new CategoryAcc(window.size()));
				acc.values[i] = group.totals();
				for (Part part : group.parts()) {
					acc.parts.computeIfAbsent(part.accountId(), id -> new Totals[window.size()])[i] = part.totals();
					for (MonthLine line : part.lines()) {
						PayeeKey key = payees.getOrDefault(line.transactionId(), new PayeeKey(null, line.name()));
						acc.payees.computeIfAbsent(key.payeeId() != null ? "payee:" + key.payeeId() : "name:" + key.name(),
								k -> new PayeeAcc(key)).add(line, period, levels.get(i) == CoverageLevel.COVERED);
					}
				}
			}
		}
		List<CategoryTrend> trends = new ArrayList<>();
		categories.forEach((id, acc) -> trends.add(acc.toTrend(id, levels, coveredMonths, lastInProgress)));
		trends.sort(Comparator.comparing((CategoryTrend trend) -> trend.accountId() == null)
			.thenComparing(trend -> sum(trend.values()), BY_TOTAL_DESC));
		return new Trends(months, trends);
	}

	/** Coberto sem gasto vira zero; sem cobertura fica nulo. */
	private static List<Totals> filled(Totals[] values, List<CoverageLevel> levels) {
		List<Totals> result = new ArrayList<>(values.length);
		for (int i = 0; i < values.length; i++) {
			result.add(levels.get(i) == CoverageLevel.NONE ? null : values[i] != null ? values[i] : Totals.ZERO);
		}
		return result;
	}

	private static Totals sum(Collection<Totals> values) {
		return values.stream().filter(Objects::nonNull).reduce(Totals.ZERO, Totals::plus);
	}

	private static Comparison compare(List<Totals> values, List<CoverageLevel> levels, boolean lastInProgress,
			Function<Totals, BigDecimal> view) {
		return Comparison.of(values.stream().map(value -> value == null ? null : view.apply(value)).toList(), levels,
				lastInProgress);
	}

	private static final class CategoryAcc {

		private final Totals[] values;

		private final Map<Long, Totals[]> parts = new LinkedHashMap<>();

		private final Map<String, PayeeAcc> payees = new LinkedHashMap<>();

		CategoryAcc(int size) {
			this.values = new Totals[size];
		}

		CategoryTrend toTrend(Long id, List<CoverageLevel> levels, int coveredMonths, boolean lastInProgress) {
			List<Totals> filled = filled(values, levels);
			List<PartTrend> partTrends = new ArrayList<>();
			parts.forEach((partId, partValues) -> {
				List<Totals> partFilled = filled(partValues, levels);
				partTrends.add(new PartTrend(partId, partFilled, compare(partFilled, levels, lastInProgress, Totals::total),
						compare(partFilled, levels, lastInProgress, Totals::dayToDay)));
			});
			partTrends.sort(Comparator.comparing((PartTrend part) -> sum(part.values()), BY_TOTAL_DESC));
			List<PayeeTrend> payeeTrends = payees.values()
				.stream()
				.map(payee -> payee.toTrend(coveredMonths))
				.sorted(Comparator.comparing(PayeeTrend::total, BY_TOTAL_DESC))
				.limit(TOP_PAYEES)
				.toList();
			return new CategoryTrend(id, filled, compare(filled, levels, lastInProgress, Totals::total),
					compare(filled, levels, lastInProgress, Totals::dayToDay), partTrends, payeeTrends);
		}
	}

	private static final class PayeeAcc {

		private final PayeeKey key;

		private Totals total = Totals.ZERO;

		/** Só dos meses cobertos por inteiro: a base da média. */
		private Totals covered = Totals.ZERO;

		private final Set<YearMonth> months = new HashSet<>();

		PayeeAcc(PayeeKey key) {
			this.key = key;
		}

		void add(MonthLine line, YearMonth period, boolean coveredMonth) {
			total = total.plus(line.amount(), line.extraordinary());
			if (coveredMonth) {
				covered = covered.plus(line.amount(), line.extraordinary());
			}
			months.add(period);
		}

		PayeeTrend toTrend(int coveredMonths) {
			Totals average = coveredMonths == 0 ? null
					: new Totals(divide(covered.total(), coveredMonths), divide(covered.dayToDay(), coveredMonths));
			return new PayeeTrend(key.payeeId(), key.name(), total, average, months.size());
		}

		private static BigDecimal divide(BigDecimal amount, int by) {
			return amount.divide(BigDecimal.valueOf(by), Money.SCALE, RoundingMode.HALF_UP);
		}
	}
}
