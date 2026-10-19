package dev.financas.boot.domain.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import dev.financas.boot.domain.demo.DemoLife.Fact;
import dev.financas.boot.domain.demo.DemoLife.Phase;

/** As invariantes da vida fictícia, para qualquer semente e qualquer dia de hoje. */
class DemoLifePropertyTest {

	@Provide
	Arbitrary<LocalDate> days() {
		return Arbitraries.integers().between(0, 3000).map(offset -> LocalDate.of(2024, 1, 1).plusDays(offset));
	}

	@Property(tries = 150)
	void sameInputSameOutput(@ForAll long seed, @ForAll("days") LocalDate today) {
		assertThat(DemoLife.generate(seed, today)).isEqualTo(DemoLife.generate(seed, today));
	}

	@Property(tries = 150)
	void noZeroValueAndNothingOutsideTheHistory(@ForAll long seed, @ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);

		assertThat(life.facts()).allSatisfy(fact -> {
			assertThat(fact.amount().signum()).isNotZero();
			assertThat(fact.date()).isBetween(life.historyStart(), today);
		});
		assertThat(life.historyStart()).isEqualTo(YearMonth.from(today).minusMonths(6).atDay(1));
	}

	@Property(tries = 150)
	void theAnchorIsTheOpeningPlusWhatWasPostedBeforeTheSnapshotDayInBothSnapshots(@ForAll long seed,
			@ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);

		for (int snapshot : new int[] { 1, 2 }) {
			BigDecimal postedBefore = sum(life, snapshot, fact -> fact.date().isBefore(today));
			BigDecimal postedFromToday = sum(life, snapshot, fact -> !fact.date().isBefore(today));

			assertThat(life.balance(snapshot).subtract(postedFromToday))
				.isEqualByComparingTo(life.checking().opening().add(postedBefore));
		}
	}

	private static BigDecimal sum(DemoLife life, int snapshot, java.util.function.Predicate<Fact> when) {
		return life.facts()
			.stream()
			.filter(fact -> fact.visibleIn(snapshot) && !fact.pendingIn(snapshot) && when.test(fact))
			.map(Fact::amount)
			.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	@Property(tries = 150)
	void theBalanceNeverGoesNegative(@ForAll long seed, @ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);
		TreeMap<LocalDate, BigDecimal> perDay = new TreeMap<>();
		life.facts().forEach(fact -> perDay.merge(fact.date(), fact.amount(), BigDecimal::add));
		BigDecimal running = life.checking().opening();
		for (BigDecimal day : perDay.values()) {
			running = running.add(day);
			assertThat(running.signum()).isGreaterThanOrEqualTo(0);
		}
	}

	@Property(tries = 150)
	void unclassifiedOnesHaveTheirLimitsWhateverTheDay(@ForAll long seed, @ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);
		YearMonth current = YearMonth.from(today);

		long inCurrent = count(life, month -> month.equals(current));
		long inPrevious = count(life, month -> month.equals(current.minusMonths(1)));
		long older = count(life, month -> month.isBefore(current.minusMonths(1)));

		assertThat(inCurrent).isBetween(10L, 15L);
		assertThat(inPrevious).isBetween(2L, 4L);
		assertThat(older).isZero();
	}

	private static long count(DemoLife life, java.util.function.Predicate<YearMonth> month) {
		return life.facts().stream().filter(fact -> fact.toClassify() && month.test(YearMonth.from(fact.date()))).count();
	}

	@Property(tries = 150)
	void pendingOnesAreOnlyInTheLastTwoDaysAndNewOnesOnlyToday(@ForAll long seed, @ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);

		assertThat(life.facts()).filteredOn(fact -> fact.phase() == Phase.PENDING)
			.isNotEmpty()
			.allSatisfy(fact -> assertThat(fact.date()).isBetween(today.minusDays(1), today));
		assertThat(life.facts()).filteredOn(fact -> fact.phase() == Phase.NEW)
			.isNotEmpty()
			.allSatisfy(fact -> assertThat(fact.date()).isEqualTo(today));
		Set<String> ids = new HashSet<>();
		life.facts().forEach(fact -> {
			assertThat(ids.add(fact.idIn(1))).isTrue();
			if (fact.phase() == Phase.PENDING) {
				assertThat(ids.add(fact.idIn(2))).isTrue();
			}
		});
	}

	@Property(tries = 20)
	void payeeNamesAreNotSharedAndEveryDocumentFailsTheCheckDigit(@ForAll long seed, @ForAll("days") LocalDate today) {
		DemoLife life = DemoLife.generate(seed, today);

		List<String> names = life.registry().payees().stream().flatMap(payee -> payee.names().stream()).toList();
		assertThat(names).doesNotHaveDuplicates();
		life.facts().stream().map(Fact::counterparty).filter(Objects::nonNull).forEach(party -> {
			assertThat(party.document()).isNotNull();
			assertThat(validDocument(party.document())).as(party.name()).isFalse();
		});
		life.registry()
			.payees()
			.stream()
			.filter(payee -> payee.document() != null)
			.forEach(payee -> assertThat(validDocument(payee.document())).isFalse());
	}

	/** Os dígitos verificadores de CPF (11 dígitos) e CNPJ (14) conferem? */
	static boolean validDocument(String document) {
		String digits = document.replaceAll("\\D", "");
		if (digits.length() == 11) {
			return cpfDigit(digits, 9, 10) == digits.charAt(9) - '0' && cpfDigit(digits, 10, 11) == digits.charAt(10) - '0';
		}
		if (digits.length() == 14) {
			int[] weights1 = { 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2 };
			int[] weights2 = { 6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2 };
			return cnpjDigit(digits, weights1) == digits.charAt(12) - '0'
					&& cnpjDigit(digits, weights2) == digits.charAt(13) - '0';
		}
		return false;
	}

	private static int cpfDigit(String digits, int length, int firstWeight) {
		int sum = 0;
		for (int i = 0; i < length; i++) {
			sum += (digits.charAt(i) - '0') * (firstWeight - i);
		}
		int rest = sum * 10 % 11;
		return rest == 10 ? 0 : rest;
	}

	private static int cnpjDigit(String digits, int[] weights) {
		int sum = 0;
		for (int i = 0; i < weights.length; i++) {
			sum += (digits.charAt(i) - '0') * weights[i];
		}
		int rest = sum % 11;
		return rest < 2 ? 0 : 11 - rest;
	}
}
