package dev.financas.boot.domain.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.demo.DemoLife.Fact;
import dev.financas.boot.domain.demo.DemoLife.Operation;
import dev.financas.boot.domain.demo.DemoLife.Phase;

/** A vida fictícia: o que ela tem, mês a mês, para a demonstração mostrar (ADR-0024, item 3). */
class DemoLifeTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);

	private final DemoLife life = DemoLife.generate(42, TODAY);

	@Test
	void theHistoryStartsOnTheFirstDayOfTheSixthMonthBackAndNothingIsDatedAfterToday() {
		assertThat(life.historyStart()).isEqualTo(LocalDate.of(2026, 4, 1));
		assertThat(life.facts()).isNotEmpty()
			.allSatisfy(fact -> assertThat(fact.date()).isBetween(life.historyStart(), TODAY));
	}

	@Test
	void sameSeedAndDaySameLifeAndAnotherSeedAnotherLife() {
		assertThat(DemoLife.generate(42, TODAY).facts()).isEqualTo(life.facts());
		assertThat(DemoLife.generate(43, TODAY).facts()).isNotEqualTo(life.facts());
	}

	@Test
	void everyMonthHasSalaryOnABusinessDayAndRentAndYield() {
		for (YearMonth month = YearMonth.from(life.historyStart()); !month.isAfter(
				YearMonth.from(TODAY)); month = month.plusMonths(1)) {
			List<Fact> inMonth = inMonth(month);
			assertThat(inMonth).filteredOn(fact -> fact.operation() == Operation.SALARY).hasSize(1).allSatisfy(fact -> {
				assertThat(fact.amount().signum()).isPositive();
				assertThat(fact.date().getDayOfWeek()).isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
			});
			assertThat(inMonth)
				.anyMatch(fact -> fact.counterparty() != null && fact.counterparty().name().equals("IMOBILIARIA CASA NOVA"));
			assertThat(inMonth).anyMatch(fact -> fact.operation() == Operation.YIELD);
		}
	}

	@Test
	void unclassifiedOnesLiveOnlyInTheCurrentAndThePreviousMonth() {
		Map<YearMonth, Long> perMonth = life.facts()
			.stream()
			.filter(Fact::toClassify)
			.collect(Collectors.groupingBy(fact -> YearMonth.from(fact.date()), Collectors.counting()));

		assertThat(perMonth.get(YearMonth.from(TODAY))).isBetween(10L, 15L);
		assertThat(perMonth.get(YearMonth.from(TODAY).minusMonths(1))).isBetween(2L, 4L);
		assertThat(perMonth.keySet()).containsOnly(YearMonth.from(TODAY), YearMonth.from(TODAY).minusMonths(1));
		assertThat(life.facts()).filteredOn(Fact::toClassify)
			.allSatisfy(fact -> assertThat(fact.amount().signum()).isNegative());
	}

	@Test
	void thereIsOneRefundWithItsOutgoingPixAndOneReimbursementFromAFriend() {
		List<Fact> returned = life.facts().stream().filter(fact -> fact.description().startsWith("PIX DEVOLVIDO")).toList();
		assertThat(returned).hasSize(1);
		Fact back = returned.getFirst();
		assertThat(life.facts()).filteredOn(fact -> fact.amount().compareTo(back.amount().negate()) == 0
				&& fact.counterparty().equals(back.counterparty()) && !fact.date().isAfter(back.date()))
			.hasSize(1);

		assertThat(life.facts()).filteredOn(fact -> fact.note() != null && fact.amount().signum() > 0
				&& fact.counterparty() != null && fact.counterparty().name().equals("CAIO REZENDE PRADO"))
			.hasSize(1);
	}

	@Test
	void theRecentDaysHavePendingOnesThatSettleAndNewOnesThatOnlyComeInTheSecondSnapshot() {
		List<Fact> pending = life.facts().stream().filter(fact -> fact.phase() == Phase.PENDING).toList();
		assertThat(pending).hasSizeGreaterThanOrEqualTo(2)
			.allSatisfy(fact -> assertThat(fact.date()).isBetween(TODAY.minusDays(1), TODAY));
		Fact settled = pending.getFirst();
		assertThat(settled.pendingIn(1)).isTrue();
		assertThat(settled.pendingIn(2)).isFalse();
		assertThat(settled.idIn(2)).isNotEqualTo(settled.idIn(1));

		List<Fact> fresh = life.facts().stream().filter(fact -> fact.phase() == Phase.NEW).toList();
		assertThat(fresh).hasSizeGreaterThanOrEqualTo(2).allSatisfy(fact -> {
			assertThat(fact.date()).isEqualTo(TODAY);
			assertThat(fact.visibleIn(1)).isFalse();
			assertThat(fact.visibleIn(2)).isTrue();
		});
	}

	@Test
	void theCardAndTheSavingsAreOnTheSourceButOnlyTheCheckingAccountHasFacts() {
		assertThat(life.accounts()).extracting(DemoLife.Account::kind)
			.containsExactlyInAnyOrder(DemoLife.AccountKind.CHECKING, DemoLife.AccountKind.SAVINGS,
					DemoLife.AccountKind.CREDIT_CARD);
		assertThat(life.facts()).allSatisfy(fact -> assertThat(fact.accountId()).isEqualTo(life.checking().id()));
	}

	@Test
	void theRegistryCoversTwoLevelsOfCategoriesPayeesAndRules() {
		DemoLife.Registry registry = life.registry();

		assertThat(registry.categories()).anyMatch(category -> !category.children().isEmpty())
			.anyMatch(category -> category.flow() == DemoLife.Flow.INCOME);
		assertThat(registry.payees()).anyMatch(DemoLife.PayeeSpec::ownUntracked);
		assertThat(registry.rules()).hasSizeBetween(5, 12).anyMatch(DemoLife.RuleSpec::extraordinary);
		List<String> categoryNames = registry.categories()
			.stream()
			.flatMap(category -> Stream.concat(Stream.of(category.name()), category.children().stream()))
			.toList();
		assertThat(categoryNames).doesNotHaveDuplicates();
		registry.payees()
			.stream()
			.map(DemoLife.PayeeSpec::category)
			.filter(Objects::nonNull)
			.forEach(name -> assertThat(categoryNames).contains(name));
		registry.rules()
			.stream()
			.map(DemoLife.RuleSpec::category)
			.forEach(name -> assertThat(categoryNames).contains(name));
	}

	@Test
	void amountsAreInTheLedgerSignWithTwoDecimals() {
		assertThat(life.facts()).allSatisfy(fact -> assertThat(fact.amount().scale()).isEqualTo(2));
		assertThat(life.facts()).anyMatch(fact -> fact.amount().compareTo(BigDecimal.ZERO) > 0)
			.anyMatch(fact -> fact.amount().compareTo(BigDecimal.ZERO) < 0);
	}

	private List<Fact> inMonth(YearMonth month) {
		return life.facts().stream().filter(fact -> YearMonth.from(fact.date()).equals(month)).toList();
	}
}
