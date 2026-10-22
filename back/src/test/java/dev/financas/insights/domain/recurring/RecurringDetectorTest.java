package dev.financas.insights.domain.recurring;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.Channel;

/** O que se repete todo mês (porte do {@code RecurringDetectorTest} do v0, ADR-0007). */
class RecurringDetectorTest {

	private static final List<YearMonth> JUN_TO_AUG = List.of(YearMonth.of(2026, 6), YearMonth.of(2026, 7),
			YearMonth.of(2026, 8));

	private static final List<YearMonth> MAY_TO_OCT = List.of(YearMonth.of(2026, 5), YearMonth.of(2026, 6),
			YearMonth.of(2026, 7), YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10));

	private long ids;

	/** Uma compra no cartão de débito: cobrança que cai no dia em que é feita. */
	private RecurringCandidate tx(String date, String key, String amount) {
		return tx(date, key, amount, Channel.DEBIT);
	}

	/** Um Pix: pago à mão, no dia em que a pessoa lembra. */
	private RecurringCandidate pix(String date, String key, String amount) {
		return tx(date, key, amount, Channel.PIX);
	}

	private RecurringCandidate tx(String date, String key, String amount, Channel channel) {
		return new RecurringCandidate(++ids, LocalDate.parse(date), new BigDecimal(amount), key, key, channel, null);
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
	void sameValueOnScatteredDaysByCardIsNotABill() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-03", "key:RESTAURANTE BOM", "80.00"),
				tx("2026-07-25", "key:RESTAURANTE BOM", "80.00"), tx("2026-08-12", "key:RESTAURANTE BOM", "80.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void withoutTheChannelTheDayStillCounts() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-03", "key:FEIRA", "80.00", null),
				tx("2026-07-25", "key:FEIRA", "80.00", null), tx("2026-08-12", "key:FEIRA", "80.00", null));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void aPaymentByHandHasNoFixedDay() {
		// a aula de bateria: o mesmo valor todo mês, pago por Pix no dia em que deu (do dia 2 ao 29)
		List<RecurringCandidate> txs = List.of(pix("2026-06-02", "payee:7", "390.00"),
				pix("2026-07-07", "payee:7", "390.00"), pix("2026-08-18", "payee:7", "390.00"),
				pix("2026-09-29", "payee:7", "390.00"));

		assertThat(RecurringDetector.detect(txs, MAY_TO_OCT)).singleElement().satisfies(payment -> {
			assertThat(payment.typicalAmount()).isEqualByComparingTo("390.00");
			assertThat(payment.confident()).isTrue();
		});
	}

	@Test
	void aPaymentByHandMixedWithCardKeepsTheDay() {
		List<RecurringCandidate> txs = List.of(pix("2026-06-02", "payee:8", "390.00"),
				tx("2026-07-17", "payee:8", "390.00"), pix("2026-08-29", "payee:8", "390.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void anExtraPaymentInTheMonthDoesNotBreakTheMonthlyAmount() {
		// o futebol: R$ 55 todo mês por Pix; em maio, R$ 25 a mais para a mesma pessoa, e em julho no dia 20
		List<RecurringCandidate> txs = List.of(pix("2026-05-07", "payee:3", "55.00"),
				pix("2026-05-07", "payee:3", "25.00"), pix("2026-06-10", "payee:3", "55.00"),
				pix("2026-07-20", "payee:3", "55.00"), pix("2026-08-10", "payee:3", "55.00"),
				pix("2026-09-08", "payee:3", "55.00"));

		assertThat(RecurringDetector.detect(txs, MAY_TO_OCT)).singleElement().satisfies(payment -> {
			assertThat(payment.typicalAmount()).isEqualByComparingTo("55.00");
			assertThat(payment.months()).hasSize(5);
			assertThat(payment.occurrences()).hasSize(6);
		});
	}

	@Test
	void anExtraChargeByCardAlsoKeepsTheBill() {
		List<RecurringCandidate> txs = List.of(tx("2026-06-10", "key:ACADEMIA FORTE", "99.90"),
				tx("2026-07-10", "key:ACADEMIA FORTE", "99.90"), tx("2026-07-22", "key:ACADEMIA FORTE", "35.00"),
				tx("2026-08-10", "key:ACADEMIA FORTE", "99.90"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).singleElement()
			.satisfies(payment -> assertThat(payment.typicalAmount()).isEqualByComparingTo("99.90"));
	}

	@Test
	void twoInstallmentsAMonthAreOneBillOfTheirSum() {
		List<RecurringCandidate> txs = new ArrayList<>();
		for (String month : List.of("06", "07", "08")) {
			txs.add(tx("2026-" + month + "-05", "key:ESCOLA", "250.00"));
			txs.add(tx("2026-" + month + "-20", "key:ESCOLA", "250.00"));
		}

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).singleElement()
			.satisfies(payment -> assertThat(payment.typicalAmount()).isEqualByComparingTo("500.00"));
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

	@Test
	void presenceOfExactlySixtyPercentCountsAndBelowDoesNot() {
		List<YearMonth> fiveMonths = List.of(YearMonth.of(2026, 4), YearMonth.of(2026, 5), YearMonth.of(2026, 6),
				YearMonth.of(2026, 7), YearMonth.of(2026, 8));
		List<RecurringCandidate> threeOfFive = List.of(tx("2026-04-05", "key:STREAMING X", "39.90"),
				tx("2026-06-05", "key:STREAMING X", "39.90"), tx("2026-08-05", "key:STREAMING X", "39.90"));
		List<RecurringCandidate> twoOfFive = List.of(tx("2026-04-05", "key:STREAMING X", "39.90"),
				tx("2026-08-05", "key:STREAMING X", "39.90"));

		assertThat(RecurringDetector.detect(threeOfFive, fiveMonths)).hasSize(1);
		assertThat(RecurringDetector.detect(twoOfFive, fiveMonths)).isEmpty();
	}

	@Test
	void theToleranceIsTwentyPercentAroundTheTypicalAmountInclusive() {
		// típico 100 (mediana de 100, 100, 120): 120 está no limite de 20%
		List<RecurringCandidate> atTheLimit = List.of(tx("2026-06-10", "key:A", "100.00"),
				tx("2026-07-10", "key:A", "100.00"), tx("2026-08-10", "key:A", "120.00"));
		List<RecurringCandidate> pastTheLimit = List.of(tx("2026-06-10", "key:B", "100.00"),
				tx("2026-07-10", "key:B", "100.00"), tx("2026-08-10", "key:B", "120.01"));

		assertThat(RecurringDetector.detect(atTheLimit, JUN_TO_AUG)).hasSize(1);
		assertThat(RecurringDetector.detect(pastTheLimit, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void theDayMayDriftSevenDaysFromTheTypicalOneButNotEight() {
		List<RecurringCandidate> sevenDays = List.of(tx("2026-06-10", "key:A", "50.00"),
				tx("2026-07-10", "key:A", "50.00"), tx("2026-08-17", "key:A", "50.00"));
		List<RecurringCandidate> eightDays = List.of(tx("2026-06-10", "key:B", "50.00"),
				tx("2026-07-10", "key:B", "50.00"), tx("2026-08-18", "key:B", "50.00"));

		assertThat(RecurringDetector.detect(sevenDays, JUN_TO_AUG)).hasSize(1);
		assertThat(RecurringDetector.detect(eightDays, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void theTypicalAmountIsTheMedianAndTheAverageOfTheMiddleOnesWhenEven() {
		List<RecurringCandidate> even = List.of(tx("2026-07-10", "key:A", "100.00"),
				tx("2026-08-10", "key:A", "110.00"));
		List<RecurringCandidate> odd = List.of(tx("2026-06-10", "key:B", "100.00"),
				tx("2026-07-10", "key:B", "104.00"), tx("2026-08-10", "key:B", "110.00"));

		assertThat(RecurringDetector.detect(even, List.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8))))
			.singleElement()
			.satisfies(p -> assertThat(p.typicalAmount()).isEqualByComparingTo("105.00"));
		assertThat(RecurringDetector.detect(odd, JUN_TO_AUG)).singleElement()
			.satisfies(p -> assertThat(p.typicalAmount()).isEqualByComparingTo("104.00"));
	}

	@Test
	void theLatestIsTheMostRecentOccurrenceEvenWhenGivenOutOfOrder() {
		List<RecurringCandidate> txs = List.of(tx("2026-08-10", "key:A", "50.00"), tx("2026-06-10", "key:A", "50.00"),
				tx("2026-07-10", "key:A", "50.00"));

		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).singleElement().satisfies(p -> {
			assertThat(p.latest().date()).isEqualTo(LocalDate.parse("2026-08-10"));
			assertThat(p.occurrences()).extracting(RecurringCandidate::date)
				.containsExactly(LocalDate.parse("2026-06-10"), LocalDate.parse("2026-07-10"),
						LocalDate.parse("2026-08-10"));
		});
	}
}
