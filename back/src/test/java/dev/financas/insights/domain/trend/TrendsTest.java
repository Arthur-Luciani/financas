package dev.financas.insights.domain.trend;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaSubcategoria;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.insights.domain.month.Totals;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/** As Tendências: cada mês da janela é o resumo do Mês (ADR-0013, item 2), com a cobertura no lugar dos extratos. */
class TrendsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

	private final Account corrente = umaCorrente();

	private final Account mercado = umaCategoria("Mercado");

	private final Account lazer = umaCategoria("Lazer");

	private final Account futebol = umaSubcategoria(lazer, "Futebol");

	private final Account receitas = umaCategoriaDeReceita("Receitas");

	private final List<Account> accounts = List.of(corrente, mercado, lazer, futebol, receitas, A_CLASSIFICAR);

	/** Coberto de 15/05 até ontem, com um buraco em julho. */
	private final MonthCoverage coverage = MonthCoverage.of(List.of(List.of(
			new DateRange(LocalDate.parse("2026-05-15"), LocalDate.parse("2026-06-30")),
			new DateRange(LocalDate.parse("2026-08-01"), LocalDate.parse("2026-10-09")))), TODAY);

	private final Map<Long, PayeeKey> payees = new HashMap<>();

	private final Map<YearMonth, List<Transaction>> byMonth = new LinkedHashMap<>();

	private Transaction spent(String amount, Account category, YearMonth month, Long payeeId, String payee) {
		Transaction tx = umaPendente(corrente, valor(amount).negate().toPlainString(), month.atDay(5))
			.classify(category, ClassificationSource.MANUAL);
		byMonth.computeIfAbsent(month, key -> new java.util.ArrayList<>()).add(tx);
		payees.put(tx.id(), new PayeeKey(payeeId, payee));
		return tx;
	}

	/** O gasto, quando o teste não precisa da transação. */
	private void spend(String amount, Account category, YearMonth month, Long payeeId, String payee) {
		var _ = spent(amount, category, month, payeeId, payee);
	}

	private Map<YearMonth, MonthSummary> summaries() {
		Map<YearMonth, MonthSummary> summaries = new HashMap<>();
		byMonth.forEach((month, txs) -> summaries.put(month, MonthSummary.of(month, txs, accounts, Map.of())));
		return summaries;
	}

	private Trends trends(YearMonth to, int months) {
		List<YearMonth> window = Trends.window(to, months, coverage);
		return Trends.of(window, coverage, summaries(), payees);
	}

	@Test
	void theWindowStartsAtTheFirstMonthWithDataAndEndsAtTheLastByDefault() {
		assertThat(Trends.window(null, 12, coverage)).containsExactly(YearMonth.of(2026, 5), YearMonth.of(2026, 6),
				YearMonth.of(2026, 7), YearMonth.of(2026, 8), YearMonth.of(2026, 9));
		assertThat(Trends.window(null, 12, MonthCoverage.of(List.of(List.of(
				new DateRange(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-08")))), TODAY)))
			.as("só o mês corrente tem dado")
			.containsExactly(YearMonth.of(2026, 10));
		assertThat(Trends.window(YearMonth.of(2026, 9), 2, coverage)).containsExactly(YearMonth.of(2026, 8),
				YearMonth.of(2026, 9));
		assertThat(Trends.window(null, 6, MonthCoverage.of(List.of(), TODAY))).isEmpty();
		assertThatThrownBy(() -> Trends.window(null, 13, coverage)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Trends.window(null, 0, coverage)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void eachMonthIsTheMonthSummaryAndAMonthWithoutCoverageIsNull() {
		spend("100.00", mercado, YearMonth.of(2026, 6), 1L, "Zaffari");
		spend("40.00", mercado, YearMonth.of(2026, 7), 1L, "Zaffari");
		spend("120.00", mercado, YearMonth.of(2026, 8), 1L, "Zaffari");
		Map<YearMonth, MonthSummary> summaries = summaries();

		Trends trends = trends(YearMonth.of(2026, 8), 3);

		assertThat(trends.months()).extracting(TrendMonth::period, TrendMonth::coverage)
			.containsExactly(tuple(YearMonth.of(2026, 6), CoverageLevel.COVERED),
					tuple(YearMonth.of(2026, 7), CoverageLevel.NONE), tuple(YearMonth.of(2026, 8), CoverageLevel.COVERED));
		assertThat(trends.months().get(1).spent()).isNull();
		assertThat(trends.months().get(2).spent()).isEqualTo(summaries.get(YearMonth.of(2026, 8)).spent());
		CategoryTrend mercadoTrend = trends.categories().getFirst();
		assertThat(mercadoTrend.values()).containsExactly(new Totals(valor("100.00"), valor("100.00")), null,
				new Totals(valor("120.00"), valor("120.00")));
		assertThat(mercadoTrend.total().average()).isEqualTo(valor("100.00"));
	}

	@Test
	void aCoveredMonthWithoutSpendingInTheCategoryIsZeroAndThePartialMonthStaysOutOfTheAverage() {
		spend("10.00", mercado, YearMonth.of(2026, 5), 1L, "Zaffari");
		spend("90.00", lazer, YearMonth.of(2026, 6), 2L, "Clube");
		spend("100.00", mercado, YearMonth.of(2026, 8), 1L, "Zaffari");
		spend("300.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari");

		Trends trends = trends(YearMonth.of(2026, 9), 5);

		CategoryTrend mercadoTrend = trends.categories().getFirst();
		assertThat(mercadoTrend.accountId()).isEqualTo(mercado.id());
		assertThat(mercadoTrend.values()).extracting(value -> value == null ? null : value.total())
			.containsExactly(valor("10.00"), valor("0.00"), null, valor("100.00"), valor("300.00"));
		assertThat(trends.months().getFirst().coverage()).isEqualTo(CoverageLevel.PARTIAL);
		assertThat(mercadoTrend.total().average()).isEqualTo(valor("50.00"));
		assertThat(mercadoTrend.total().baseMonths()).isEqualTo(2);
	}

	@Test
	void subcategoriesAndPayeesOpenTheCategory() {
		spend("55.00", futebol, YearMonth.of(2026, 8), 3L, "Clube");
		spend("20.00", lazer, YearMonth.of(2026, 8), 4L, "Cinema");
		spend("55.00", futebol, YearMonth.of(2026, 9), 3L, "Clube");
		spend("10.00", lazer, YearMonth.of(2026, 9), null, "Pipoca");

		CategoryTrend lazerTrend = trends(YearMonth.of(2026, 9), 2).categories().getFirst();

		assertThat(lazerTrend.parts()).extracting(PartTrend::accountId).containsExactly(futebol.id(), null);
		assertThat(lazerTrend.payees()).extracting(PayeeTrend::payeeId, PayeeTrend::name,
				payee -> payee.total().total(), PayeeTrend::months)
			.containsExactly(tuple(3L, "Clube", valor("110.00"), 2), tuple(4L, "Cinema", valor("20.00"), 1),
					tuple(null, "Pipoca", valor("10.00"), 1));
		assertThat(lazerTrend.payees().getFirst().average()).isEqualTo(new Totals(valor("55.00"), valor("55.00")));
	}

	@Test
	void thePayeeAverageIsOverTheCoveredMonthsOnly() {
		spend("100.00", mercado, YearMonth.of(2026, 5), 1L, "Zaffari");
		spend("100.00", mercado, YearMonth.of(2026, 6), 1L, "Zaffari");
		spend("100.00", mercado, YearMonth.of(2026, 8), 1L, "Zaffari");

		PayeeTrend zaffari = trends(YearMonth.of(2026, 8), 4).categories().getFirst().payees().getFirst();

		assertThat(zaffari.total().total()).isEqualTo(valor("300.00"));
		assertThat(zaffari.months()).isEqualTo(3);
		assertThat(zaffari.average()).as("maio é parcial e julho não tem cobertura")
			.isEqualTo(new Totals(valor("100.00"), valor("100.00")));
	}

	@Test
	void byDefaultTheWindowEndsAtTheLastClosedMonthAndTheCurrentMonthIsNeverRelevant() {
		assertThat(Trends.window(null, 2, coverage)).as("outubro ainda está em andamento")
			.containsExactly(YearMonth.of(2026, 8), YearMonth.of(2026, 9));
		spend("100.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari");
		spend("10.00", mercado, YearMonth.of(2026, 10), 1L, "Zaffari");

		Trends trends = trends(YearMonth.of(2026, 10), 2);

		assertThat(trends.months().getLast().inProgress()).isTrue();
		assertThat(trends.months().getFirst().inProgress()).isFalse();
		assertThat(trends.categories().getFirst().total().change()).isNotNull();
		assertThat(trends.categories().getFirst().total().relevant()).isFalse();
	}

	@Test
	void atMostFivePayeesPerCategory() {
		for (int i = 1; i <= 7; i++) {
			spend(i + "0.00", mercado, YearMonth.of(2026, 9), (long) i, "Loja " + i);
		}

		assertThat(trends(YearMonth.of(2026, 9), 1).categories().getFirst().payees()).hasSize(5)
			.first()
			.satisfies(payee -> assertThat(payee.name()).isEqualTo("Loja 7"));
	}

	@Test
	void uncategorizedComesLastAndTheMonthsCarryIncomeAndPending() {
		byMonth.computeIfAbsent(YearMonth.of(2026, 9), key -> new java.util.ArrayList<>())
			.add(umaPendente(corrente, "-500.00", YearMonth.of(2026, 9).atDay(3)));
		byMonth.get(YearMonth.of(2026, 9))
			.add(umaPendente(corrente, "4100.00", YearMonth.of(2026, 9).atDay(5)).classify(receitas,
					ClassificationSource.AUTO));
		spend("50.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari");

		Trends trends = trends(YearMonth.of(2026, 9), 1);

		assertThat(trends.categories()).extracting(CategoryTrend::accountId).containsExactly(mercado.id(), null);
		assertThat(trends.months().getFirst().pendingCount()).isEqualTo(1);
		assertThat(trends.months().getFirst().income()).isEqualTo(valor("4100.00"));
		assertThat(trends.months().getFirst().left()).isEqualTo(valor("3550.00"));
	}

	@Test
	void theExtraordinaryStaysOutOfTheDayToDayComparison() {
		spend("100.00", lazer, YearMonth.of(2026, 8), 1L, "Clube");
		Transaction bateria = spent("9459.00", lazer, YearMonth.of(2026, 9), 9L, "Loja de música")
			.withExtraordinary(true);
		byMonth.get(YearMonth.of(2026, 9)).set(0, bateria);
		spend("100.00", lazer, YearMonth.of(2026, 9), 1L, "Clube");

		CategoryTrend lazerTrend = trends(YearMonth.of(2026, 9), 2).categories().getFirst();

		assertThat(lazerTrend.dayToDay().last()).isEqualTo(valor("100.00"));
		assertThat(lazerTrend.dayToDay().relevant()).isFalse();
		assertThat(lazerTrend.total().last()).isEqualTo(valor("9559.00"));
		assertThat(lazerTrend.total().relevant()).isTrue();
	}

	@Test
	void categoriesAndPartsAreOrderedByTheirTotalOverTheWindow() {
		// em agosto mercado e futebol lideram; no total da janela, lazer e a parte geral passam à frente
		spend("100.00", mercado, YearMonth.of(2026, 8), 1L, "Zaffari");
		spend("5.00", lazer, YearMonth.of(2026, 8), 2L, "Cinema");
		spend("100.00", futebol, YearMonth.of(2026, 8), 3L, "Clube");
		spend("10.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari");
		spend("10.00", futebol, YearMonth.of(2026, 9), 3L, "Clube");
		spend("300.00", lazer, YearMonth.of(2026, 9), 2L, "Cinema");

		List<CategoryTrend> categories = trends(YearMonth.of(2026, 9), 2).categories();

		assertThat(categories).extracting(CategoryTrend::accountId).containsExactly(lazer.id(), mercado.id());
		assertThat(categories.getFirst().parts()).extracting(PartTrend::accountId).containsExactly(null, futebol.id());
	}

	@Test
	void thePayeeIsTheKeyWhenThereIsOneAndTheNameOtherwise() {
		spend("10.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari");
		spend("10.00", mercado, YearMonth.of(2026, 9), 1L, "Zaffari Centro");
		spend("30.00", mercado, YearMonth.of(2026, 9), null, "Banca");
		spend("30.00", mercado, YearMonth.of(2026, 9), null, "Banca");
		spend("5.00", mercado, YearMonth.of(2026, 9), 2L, "Banca");

		List<PayeeTrend> payees = trends(YearMonth.of(2026, 9), 1).categories().getFirst().payees();

		// o nome mostrado de quem tem favorecido é o da primeira linha vista; só o agrupamento é a regra
		assertThat(payees).extracting(PayeeTrend::payeeId, payee -> payee.total().total())
			.containsExactly(tuple(null, valor("60.00")), tuple(1L, valor("20.00")), tuple(2L, valor("5.00")));
		assertThat(payees).extracting(PayeeTrend::name).first().isEqualTo("Banca");
	}
}
