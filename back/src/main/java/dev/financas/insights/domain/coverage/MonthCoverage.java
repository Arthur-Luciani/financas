package dev.financas.insights.domain.coverage;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import dev.financas.ledger.domain.balance.DateRange;

/**
 * A cobertura vista por mês (ADR-0014, item 11; ADR-0019): no lugar dos "meses importados", um dia
 * tem dados quando alguma conta acompanhada o cobre. O dia de hoje ainda muda (a âncora é a da
 * véspera), então o mês corrente está coberto quando a cobertura chega a ontem.
 */
public final class MonthCoverage {

	/** As faixas cobertas, juntas e em ordem, sem sobreposição. */
	private final List<DateRange> ranges;

	private final LocalDate today;

	private MonthCoverage(List<DateRange> ranges, LocalDate today) {
		this.ranges = ranges;
		this.today = today;
	}

	/**
	 * @param perAccount as faixas cobertas de cada conta acompanhada
	 * @param today      o dia de hoje (do relógio)
	 */
	public static MonthCoverage of(Collection<List<DateRange>> perAccount, LocalDate today) {
		List<DateRange> sorted = perAccount.stream()
			.flatMap(List::stream)
			.sorted(Comparator.comparing(DateRange::from))
			.toList();
		List<DateRange> merged = new ArrayList<>();
		for (DateRange range : sorted) {
			DateRange last = merged.isEmpty() ? null : merged.getLast();
			if (last != null && !range.from().isAfter(last.to().plusDays(1))) {
				merged.set(merged.size() - 1,
						new DateRange(last.from(), range.to().isAfter(last.to()) ? range.to() : last.to()));
			}
			else {
				merged.add(range);
			}
		}
		return new MonthCoverage(List.copyOf(merged), today);
	}

	public CoverageLevel of(YearMonth month) {
		LocalDate from = month.atDay(1);
		LocalDate yesterday = today.minusDays(1);
		LocalDate to = month.atEndOfMonth().isBefore(yesterday) ? month.atEndOfMonth() : yesterday;
		if (to.isBefore(from)) {
			return month.equals(YearMonth.from(today)) && covers(yesterday) ? CoverageLevel.COVERED : CoverageLevel.NONE;
		}
		long days = ChronoUnit.DAYS.between(from, to) + 1;
		long covered = 0;
		for (DateRange range : ranges) {
			LocalDate start = range.from().isAfter(from) ? range.from() : from;
			LocalDate end = range.to().isBefore(to) ? range.to() : to;
			if (!end.isBefore(start)) {
				covered += ChronoUnit.DAYS.between(start, end) + 1;
			}
		}
		return covered == days ? CoverageLevel.COVERED : covered == 0 ? CoverageLevel.NONE : CoverageLevel.PARTIAL;
	}

	/** O mês tem algum dia coberto? */
	public boolean hasData(YearMonth month) {
		return of(month) != CoverageLevel.NONE;
	}

	private boolean covers(LocalDate day) {
		return ranges.stream().anyMatch(range -> !day.isBefore(range.from()) && !day.isAfter(range.to()));
	}

	/** O primeiro mês com dado. */
	public Optional<YearMonth> first() {
		return ranges.isEmpty() ? Optional.empty() : Optional.of(YearMonth.from(ranges.getFirst().from()));
	}

	/** O último mês com dado. */
	public Optional<YearMonth> last() {
		return ranges.isEmpty() ? Optional.empty() : Optional.of(YearMonth.from(ranges.getLast().to()));
	}

	/** Os meses que existem: do primeiro com dado até o corrente (ou o último com dado, se depois). */
	public List<YearMonth> months() {
		if (ranges.isEmpty()) {
			return List.of();
		}
		YearMonth current = YearMonth.from(today);
		YearMonth end = last().orElseThrow().isAfter(current) ? last().orElseThrow() : current;
		List<YearMonth> months = new ArrayList<>();
		for (YearMonth month = first().orElseThrow(); !month.isAfter(end); month = month.plusMonths(1)) {
			months.add(month);
		}
		return months;
	}
}
