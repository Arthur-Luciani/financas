package dev.financas.insights.domain.trend;

import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.insights.domain.coverage.CoverageLevel;

/** O último mês contra a média dos anteriores (porte do {@code compare} do v0, ADR-0013, item 4). */
class ComparisonTest {

	private static final CoverageLevel C = CoverageLevel.COVERED;

	private static final CoverageLevel P = CoverageLevel.PARTIAL;

	private static final CoverageLevel N = CoverageLevel.NONE;

	private static Comparison compare(List<CoverageLevel> coverage, String... values) {
		List<java.math.BigDecimal> amounts = new ArrayList<>();
		Arrays.stream(values).forEach(value -> amounts.add(value == null ? null : valor(value)));
		return Comparison.of(amounts, coverage);
	}

	@Test
	void theAverageIsOfThePreviousCoveredMonthsAndAMonthWithoutSpendingCountsAsZero() {
		Comparison c = compare(List.of(C, C, C, C), "100.00", "0.00", "200.00", "150.00");

		assertThat(c.last()).isEqualTo(valor("150.00"));
		assertThat(c.average()).isEqualTo(valor("100.00"));
		assertThat(c.baseMonths()).isEqualTo(3);
		assertThat(c.diff()).isEqualTo(valor("50.00"));
		assertThat(c.change()).isEqualByComparingTo("0.5");
		assertThat(c.relevant()).isTrue();
		assertThat(c.isNew()).isFalse();
	}

	@Test
	void monthsWithoutCoverageOrPartialStayOutOfTheAverage() {
		Comparison c = compare(List.of(P, N, C, C), "10.00", null, "300.00", "300.00");

		assertThat(c.average()).isEqualTo(valor("300.00"));
		assertThat(c.baseMonths()).isEqualTo(1);
		assertThat(c.change()).isEqualByComparingTo("0");
		assertThat(c.relevant()).isFalse();
	}

	@Test
	void aChangeIsRelevantOnlyWithTwentyPercentAndFiftyReais() {
		assertThat(compare(List.of(C, C), "100.00", "140.00").relevant()).as("40%, mas R$ 40").isFalse();
		assertThat(compare(List.of(C, C), "1000.00", "1100.00").relevant()).as("R$ 100, mas 10%").isFalse();
		assertThat(compare(List.of(C, C), "1000.00", "750.00").relevant()).as("−25% e −R$ 250").isTrue();
	}

	@Test
	void withoutAPreviousMonthThereIsNothingToCompare() {
		Comparison c = compare(List.of(C), "80.00");

		assertThat(c.average()).isNull();
		assertThat(c.diff()).isNull();
		assertThat(c.change()).isNull();
		assertThat(c.relevant()).isFalse();
	}

	@Test
	void aCategoryThatOnlyShowsUpInTheLastMonthIsNew() {
		Comparison c = compare(List.of(C, C, C), "0.00", "0.00", "90.00");

		assertThat(c.isNew()).isTrue();
		assertThat(c.change()).isNull();
		assertThat(c.relevant()).isTrue();
	}

	@Test
	void theLastMonthWithoutCoverageHasNoValue() {
		Comparison c = compare(List.of(C, N), "80.00", null);

		assertThat(c.last()).isNull();
		assertThat(c.average()).isEqualTo(valor("80.00"));
		assertThat(c.diff()).isNull();
	}

	@Test
	void theRelevanceLimitsAreInclusive() {
		assertThat(compare(List.of(C, C), "250.00", "300.00").relevant()).as("R$ 50 e 20%").isTrue();
		assertThat(compare(List.of(C, C), "250.00", "299.99").relevant()).as("R$ 49,99").isFalse();
		assertThat(compare(List.of(C, C), "100.00", "150.00").relevant()).as("R$ 50 e 50%").isTrue();
		assertThat(compare(List.of(C, C), "100.00", "149.99").relevant()).as("R$ 49,99 e 50%").isFalse();
		assertThat(compare(List.of(C, C), "1000.00", "1199.00").relevant()).as("19,9%").isFalse();
		assertThat(compare(List.of(C, C), "1000.00", "1200.00").relevant()).as("20%").isTrue();
	}

	@Test
	void anAverageOfZeroWithNothingInTheLastMonthIsNotNewNorDivided() {
		Comparison c = compare(List.of(C, C), "0.00", "0.00");

		assertThat(c.change()).isNull();
		assertThat(c.isNew()).isFalse();
		assertThat(c.relevant()).isFalse();
		assertThat(c.diff()).isEqualTo(valor("0.00"));
	}

	@Test
	void aWindowWithoutMonthsHasNothing() {
		Comparison c = Comparison.of(List.of(), List.of());

		assertThat(c.last()).isNull();
		assertThat(c.average()).isNull();
		assertThat(c.baseMonths()).isZero();
		assertThat(c.relevant()).isFalse();
	}

	@Test
	void aMonthInProgressIsNeverRelevant() {
		Comparison c = Comparison.of(List.of(valor("100.00"), valor("500.00")), List.of(C, C), true);

		assertThat(c.diff()).isEqualTo(valor("400.00"));
		assertThat(c.relevant()).isFalse();
	}
}
