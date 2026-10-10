package dev.financas.insights.domain.recurring;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** O que se repete todo mês (porte do {@code RecurringDetectorTest} do v0, ADR-0007). */
class RecurringDetectorTest {

	private static final List<YearMonth> JUN_TO_AUG = List.of(YearMonth.of(2026, 6), YearMonth.of(2026, 7),
			YearMonth.of(2026, 8));

	private long ids;

	private RecurringCandidate tx(String date, String key, String amount) {
		return new RecurringCandidate(++ids, LocalDate.parse(date), new BigDecimal(amount), key, key);
	}

	@Test
	void monthlyStablePaymentIsRecurring() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-10", "key:ACADEMIA FORTE", "99.90"),
				tx("2026-07-10", "key:ACADEMIA FORTE", "99.90"), tx("2026-08-11", "key:ACADEMIA FORTE", "104.90"));

		List<RecurringPayment> found = RecurringDetector.detect(txs, JUN_TO_AUG);

		assertThat(found).singleElement().satisfies(payment -> {
			assertThat(payment.groupKey()).isEqualTo("key:ACADEMIA FORTE");
			assertThat(payment.typicalAmount()).isEqualByComparingTo("99.90");
			assertThat(payment.months()).isEqualTo(JUN_TO_AUG);
			assertThat(payment.confident()).isTrue();
			assertThat(payment.latest().date()).isEqualTo(LocalDate.parse("2026-08-11"));
			assertThat(payment.occurrences()).hasSize(3);
		});
	}

	@Test
	void sameValueOnScatteredDaysIsNotABill() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-03", "key:RESTAURANTE BOM", "80.00"),
				tx("2026-07-25", "key:RESTAURANTE BOM", "80.00"), tx("2026-08-12", "key:RESTAURANTE BOM", "80.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void twoMonthsOfHistoryIsOnlyProbable() {
		List<RecurringCandidate> txs = List.of(tx("2026-07-10", "key:ACADEMIA FORTE", "99.90"),
				tx("2026-08-10", "key:ACADEMIA FORTE", "99.90"));

		List<RecurringPayment> found = RecurringDetector.detect(txs,
				List.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8)));

		assertThat(found).singleElement().satisfies(payment -> assertThat(payment.confident()).isFalse());
	}

	@Test
	void frequentMerchantIsNotAMonthlyBill() {
		List<RecurringCandidate> txs = new ArrayList<>();
		for (String month : List.of("06", "07", "08")) {
			txs.add(tx("2026-" + month + "-03", "key:PADARIA DA ESQUINA", "12.00"));
			txs.add(tx("2026-" + month + "-10", "key:PADARIA DA ESQUINA", "12.00"));
			txs.add(tx("2026-" + month + "-17", "key:PADARIA DA ESQUINA", "12.00"));
		}

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void unstableAmountIsNotRecurring() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-15", "key:POSTO CENTRAL", "150.00"),
				tx("2026-07-15", "key:POSTO CENTRAL", "310.00"), tx("2026-08-15", "key:POSTO CENTRAL", "90.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void needsToShowUpInMostMonthsSinceItStarted() {
		// apareceu em junho e agosto, mas não em julho: 2 de 3 meses (67%) ainda conta
		List<RecurringCandidate> twoOfThree = List.of(tx("2026-06-05", "key:STREAMING X", "39.90"),
				tx("2026-08-05", "key:STREAMING X", "39.90"));
		assertThat(RecurringDetector.detect(twoOfThree, JUN_TO_AUG)).hasSize(1);

		// uma vez só não é recorrente
		assertThat(RecurringDetector.detect(List.of(tx("2026-08-05", "key:STREAMING X", "39.90")), JUN_TO_AUG))
			.isEmpty();

		// 2 de 4 meses (50%) não conta
		List<YearMonth> mayToAug = List.of(YearMonth.of(2026, 5), YearMonth.of(2026, 6), YearMonth.of(2026, 7),
				YearMonth.of(2026, 8));
		List<RecurringCandidate> twoOfFour = List.of(tx("2026-05-05", "key:STREAMING X", "39.90"),
				tx("2026-08-05", "key:STREAMING X", "39.90"));
		assertThat(RecurringDetector.detect(twoOfFour, mayToAug)).isEmpty();
	}

	@Test
	void needsAtLeastTwoMonthsOfData() {
		List<RecurringCandidate> txs = List.of(tx("2026-08-05", "key:STREAMING X", "39.90"));

		assertThat(RecurringDetector.detect(txs, List.of(YearMonth.of(2026, 8)))).isEmpty();
	}

	@Test
	void occurrencesOutsideTheWindowDoNotCount() {
		List<RecurringCandidate> txs = List.of(tx("2026-04-10", "key:ACADEMIA FORTE", "99.90"),
				tx("2026-08-10", "key:ACADEMIA FORTE", "99.90"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void theLargestTypicalAmountComesFirst() {
		List<RecurringCandidate> txs = List.of(tx("2026-07-05", "key:STREAMING X", "39.90"),
				tx("2026-08-05", "key:STREAMING X", "39.90"), tx("2026-07-01", "rule:3", "1500.00"),
				tx("2026-08-01", "rule:3", "1500.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).extracting(RecurringPayment::groupKey)
			.containsExactly("rule:3", "key:STREAMING X");
	}
}
