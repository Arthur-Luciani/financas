package dev.financas.insights.domain.coverage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.balance.DateRange;

/** A cobertura de cada mês, a partir das faixas cobertas das contas (ADR-0014, item 11; ADR-0019). */
class MonthCoverageTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

	private static DateRange range(String from, String to) {
		return new DateRange(LocalDate.parse(from), LocalDate.parse(to));
	}

	@Test
	void withoutAnchorsNoMonthIsCovered() {
		MonthCoverage coverage = MonthCoverage.of(List.of(), TODAY);

		assertThat(coverage.of(YearMonth.of(2026, 9))).isEqualTo(CoverageLevel.NONE);
		assertThat(coverage.first()).isEmpty();
		assertThat(coverage.months()).isEmpty();
	}

	@Test
	void aWholeMonthIsCoveredAPieceIsPartialAndOutsideIsNone() {
		MonthCoverage coverage = MonthCoverage.of(List.of(List.of(range("2025-10-09", "2026-09-30"))), TODAY);

		assertThat(coverage.of(YearMonth.of(2025, 10))).isEqualTo(CoverageLevel.PARTIAL);
		assertThat(coverage.of(YearMonth.of(2025, 11))).isEqualTo(CoverageLevel.COVERED);
		assertThat(coverage.of(YearMonth.of(2026, 9))).isEqualTo(CoverageLevel.COVERED);
		assertThat(coverage.of(YearMonth.of(2025, 9))).isEqualTo(CoverageLevel.NONE);
		assertThat(coverage.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.NONE);
	}

	@Test
	void theCurrentMonthIsCoveredWhenTheCoverageReachesThreeDaysAgo() {
		// a âncora do Pluggy é a da véspera do retrato, que chega de madrugada: fica até dois dias atrás
		MonthCoverage upToDate = MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-10-08"))), TODAY);
		MonthCoverage justInTime = MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-10-07"))), TODAY);
		MonthCoverage late = MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-10-05"))), TODAY);

		assertThat(upToDate.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.COVERED);
		assertThat(justInTime.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.COVERED);
		assertThat(late.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.PARTIAL);
		assertThat(upToDate.of(YearMonth.of(2026, 11))).isEqualTo(CoverageLevel.NONE);
	}

	@Test
	void theMonthThatJustEndedIsCoveredWhileTheSourceCatchesUp() {
		LocalDate second = LocalDate.of(2026, 10, 2);
		MonthCoverage coverage = MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-09-29"))), second);

		assertThat(coverage.of(YearMonth.of(2026, 9))).isEqualTo(CoverageLevel.COVERED);
		assertThat(coverage.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.COVERED);
	}

	@Test
	void onTheFirstDaysTheCurrentMonthFollowsTheCoverageOfThreeDaysAgo() {
		LocalDate first = LocalDate.of(2026, 10, 1);

		assertThat(MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-09-28"))), first)
			.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.COVERED);
		assertThat(MonthCoverage.of(List.of(List.of(range("2026-08-01", "2026-09-20"))), first)
			.of(YearMonth.of(2026, 10))).isEqualTo(CoverageLevel.NONE);
	}

	@Test
	void aDayIsCoveredWhenAnyAccountCoversIt() {
		MonthCoverage coverage = MonthCoverage.of(
				List.of(List.of(range("2026-08-01", "2026-08-15")), List.of(range("2026-08-16", "2026-09-10"))), TODAY);

		assertThat(coverage.of(YearMonth.of(2026, 8))).isEqualTo(CoverageLevel.COVERED);
		assertThat(coverage.of(YearMonth.of(2026, 9))).isEqualTo(CoverageLevel.PARTIAL);
	}

	@Test
	void aGapInTheMiddleMakesTheMonthPartial() {
		MonthCoverage coverage = MonthCoverage.of(
				List.of(List.of(range("2026-07-01", "2026-08-10"), range("2026-08-20", "2026-09-30"))), TODAY);

		assertThat(coverage.of(YearMonth.of(2026, 8))).isEqualTo(CoverageLevel.PARTIAL);
	}

	@Test
	void theMonthsThatExistGoFromTheFirstCoveredToTheCurrent() {
		MonthCoverage coverage = MonthCoverage.of(
				List.of(List.of(range("2026-06-20", "2026-06-30"), range("2026-08-01", "2026-08-31"))), TODAY);

		assertThat(coverage.first()).contains(YearMonth.of(2026, 6));
		assertThat(coverage.last()).contains(YearMonth.of(2026, 8));
		assertThat(coverage.months()).containsExactly(YearMonth.of(2026, 6), YearMonth.of(2026, 7),
				YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10));
	}
}
