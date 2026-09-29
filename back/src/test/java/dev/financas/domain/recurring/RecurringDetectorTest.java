package dev.financas.domain.recurring;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

class RecurringDetectorTest {

	private static final List<YearMonth> JUN_TO_AUG = List.of(YearMonth.of(2026, 6), YearMonth.of(2026, 7),
			YearMonth.of(2026, 8));

	private long ids;

	@Test
	void monthlyStablePaymentIsRecurring() {
		List<Transaction> txs = List.of(tx("2026-06-10", "ACADEMIA FORTE", "-99.90"),
				tx("2026-07-10", "ACADEMIA FORTE", "-99.90"), tx("2026-08-11", "ACADEMIA FORTE", "-104.90"));

		List<RecurringPayment> found = RecurringDetector.detect(txs, JUN_TO_AUG);

		assertThat(found).hasSize(1);
		assertThat(found.get(0).counterpartyKey()).isEqualTo("ACADEMIA FORTE");
		assertThat(found.get(0).typicalAmount()).isEqualByComparingTo("99.90");
		assertThat(found.get(0).months()).isEqualTo(JUN_TO_AUG);
		assertThat(found.get(0).confident()).isTrue();
	}

	@Test
	void sameValueOnScatteredDaysIsNotABill() {
		List<Transaction> txs = List.of(tx("2026-06-03", "RESTAURANTE BOM", "-80.00"),
				tx("2026-07-25", "RESTAURANTE BOM", "-80.00"), tx("2026-08-12", "RESTAURANTE BOM", "-80.00"));
		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void twoMonthsOfHistoryIsOnlyProbable() {
		List<Transaction> txs = List.of(tx("2026-07-10", "ACADEMIA FORTE", "-99.90"),
				tx("2026-08-10", "ACADEMIA FORTE", "-99.90"));
		List<RecurringPayment> found = RecurringDetector.detect(txs, List.of(YearMonth.of(2026, 7), YearMonth.of(2026, 8)));
		assertThat(found).hasSize(1);
		assertThat(found.get(0).confident()).isFalse();
	}

	@Test
	void frequentMerchantIsNotAMonthlyBill() {
		List<Transaction> txs = new ArrayList<>();
		for (String month : List.of("06", "07", "08")) {
			txs.add(tx("2026-" + month + "-03", "PADARIA DA ESQUINA", "-12.00"));
			txs.add(tx("2026-" + month + "-10", "PADARIA DA ESQUINA", "-12.00"));
			txs.add(tx("2026-" + month + "-17", "PADARIA DA ESQUINA", "-12.00"));
		}
		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void unstableAmountIsNotRecurring() {
		List<Transaction> txs = List.of(tx("2026-06-15", "POSTO CENTRAL", "-150.00"),
				tx("2026-07-15", "POSTO CENTRAL", "-310.00"), tx("2026-08-15", "POSTO CENTRAL", "-90.00"));
		assertThat(RecurringDetector.detect(txs, JUN_TO_AUG)).isEmpty();
	}

	@Test
	void needsToShowUpInMostMonthsSinceItStarted() {
		// apareceu em junho e agosto, mas nao em julho: 2 de 3 meses (67%) ainda conta
		List<Transaction> twoOfThree = List.of(tx("2026-06-05", "STREAMING X", "-39.90"),
				tx("2026-08-05", "STREAMING X", "-39.90"));
		assertThat(RecurringDetector.detect(twoOfThree, JUN_TO_AUG)).hasSize(1);

		// uma vez so nao e recorrente
		assertThat(RecurringDetector.detect(List.of(tx("2026-08-05", "STREAMING X", "-39.90")), JUN_TO_AUG)).isEmpty();
	}

	@Test
	void needsAtLeastTwoMonthsOfData() {
		List<Transaction> txs = List.of(tx("2026-08-05", "STREAMING X", "-39.90"));
		assertThat(RecurringDetector.detect(txs, List.of(YearMonth.of(2026, 8)))).isEmpty();
	}

	private Transaction tx(String date, String payee, String amount) {
		return Transaction.reconstruct(++ids, 1, (int) ids, LocalDate.parse(date), null, TransactionKind.DEBIT_CARD,
				"DEBITO", payee, null, new BigDecimal(amount), null, null, false, null, null,
				Instant.now());
	}
}
