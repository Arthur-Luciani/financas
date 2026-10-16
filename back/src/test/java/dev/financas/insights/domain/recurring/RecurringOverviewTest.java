package dev.financas.insights.domain.recurring;

import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Channel;

/** Os recorrentes vistos de um mês (porte do {@code GetRecurringUseCase} do v0, ADR-0007, itens 1, 5 e 6). */
class RecurringOverviewTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

	private long ids;

	private RecurringCandidate tx(String date, String key, String amount) {
		return new RecurringCandidate(++ids, LocalDate.parse(date), new BigDecimal(amount), key, key, Channel.DEBIT, null);
	}

	private final List<RecurringCandidate> candidates = List.of(tx("2026-07-05", "rule:1", "100.00"),
			tx("2026-08-05", "rule:1", "100.00"), tx("2026-09-06", "rule:1", "110.00"), tx("2026-07-20", "key:CLUBE", "50.00"),
			tx("2026-08-20", "key:CLUBE", "50.00"));

	@Test
	void theWindowIsTheLastSixMonthsWithDataUpToTheReference() {
		MonthCoverage coverage = MonthCoverage.of(List.of(List.of(
				new DateRange(LocalDate.parse("2026-01-10"), LocalDate.parse("2026-03-31")),
				new DateRange(LocalDate.parse("2026-05-01"), LocalDate.parse("2026-10-09")))), TODAY);

		assertThat(RecurringOverview.window(YearMonth.of(2026, 9), coverage)).containsExactly(YearMonth.of(2026, 3),
				YearMonth.of(2026, 5), YearMonth.of(2026, 6), YearMonth.of(2026, 7), YearMonth.of(2026, 8),
				YearMonth.of(2026, 9));
		assertThat(RecurringOverview.window(YearMonth.of(2026, 2), coverage)).containsExactly(YearMonth.of(2026, 1),
				YearMonth.of(2026, 2));
	}

	@Test
	void itemsSayWhatWasPaidInTheReferenceMonthAndWhatIsCommitted() {
		List<YearMonth> window = List.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8), YearMonth.of(2026, 9));

		RecurringOverview overview = RecurringOverview.of(YearMonth.of(2026, 9), window, candidates, Set.of(),
				valor("800.00"));

		assertThat(overview.items()).extracting(item -> item.payment().groupKey(), RecurringItem::paidAmount,
				RecurringItem::paidOn)
			.containsExactly(tuple("rule:1", valor("110.00"), LocalDate.parse("2026-09-06")),
					tuple("key:CLUBE", null, null));
		assertThat(overview.committed()).isEqualTo(valor("150.00"));
		assertThat(overview.dailySpent()).isEqualTo(valor("800.00"));
		assertThat(overview.dismissed()).isEmpty();
	}

	@Test
	void aDismissedGroupLeavesTheListAndTheCommitted() {
		List<YearMonth> window = List.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8), YearMonth.of(2026, 9));

		RecurringOverview overview = RecurringOverview.of(YearMonth.of(2026, 9), window, candidates,
				Set.of("key:CLUBE"), valor("800.00"));

		assertThat(overview.items()).extracting(item -> item.payment().groupKey()).containsExactly("rule:1");
		assertThat(overview.dismissed()).extracting(RecurringPayment::groupKey).containsExactly("key:CLUBE");
		assertThat(overview.committed()).isEqualTo(valor("100.00"));
	}
}
