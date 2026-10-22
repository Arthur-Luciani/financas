package dev.financas.insights.domain.account;

import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umCartao;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/** A tela Conta (porte do {@code GetAccountUseCase} do v0, ADR-0011): saldo calculado, curva e livro. */
class AccountActivityTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

	private final Account corrente = umaCorrente();

	private final Account abertura = saldoInicial();

	private final Account mercado = umaCategoria("Mercado");

	private final Account salario = umaCategoriaDeReceita("Salário");

	private final Account rendimentos = Contas.persistida(Account.system(SystemAccount.YIELD));

	private static LocalDate date(String iso) {
		return LocalDate.parse(iso);
	}

	private Transaction opening(String amount, String day) {
		return new Transaction(1L, date(day), List.of(umFato(corrente, amount, date(day)),
				Entry.counter(abertura.ref(), valor(amount).negate(), date(day), EntryStatus.POSTED)), null, null, false,
				ClassificationSource.AUTO);
	}

	private Transaction spent(String amount, String day) {
		return umaPendente(corrente, valor(amount).negate().toPlainString(), date(day)).classify(mercado,
				ClassificationSource.MANUAL);
	}

	private Transaction received(String amount, String day, Account category) {
		return umaPendente(corrente, amount, date(day)).classify(category, ClassificationSource.AUTO);
	}

	private BalanceCheck check(String day, String balance, List<Transaction> txs) {
		return BalanceCheck.of(new BalanceAssertion(corrente.id(), date(day), valor(balance), null), txs);
	}

	private final List<Transaction> txs = List.of(opening("1000.00", "2026-08-03"), spent("87.40", "2026-08-03"),
			spent("12.60", "2026-08-20"), received("4100.00", "2026-09-05", salario),
			received("0.57", "2026-09-30", rendimentos), spent("300.00", "2026-10-02"),
			umaPendente(umFato(corrente, "-45.00", date("2026-10-09"), EntryStatus.PENDING)));

	private AccountActivity activity(List<BalanceCheck> checks) {
		return AccountActivity.of(corrente, txs, checks, TODAY, Map.of());
	}

	@Test
	void theBalanceIsComputedPostedAndWithPending() {
		AccountActivity activity = activity(List.of());

		assertThat(activity.balance()).isEqualTo(valor("4700.57"));
		assertThat(activity.balanceWithPending()).isEqualTo(valor("4655.57"));
	}

	@Test
	void theCurveHasTheDayBeforeTheFirstEntryEachDayWithMovementAndEachMonthEnd() {
		assertThat(activity(List.of()).days()).extracting(Day::date, Day::balance)
			.containsExactly(tuple(date("2026-08-02"), valor("1000.00")), tuple(date("2026-08-03"), valor("912.60")),
					tuple(date("2026-08-20"), valor("900.00")), tuple(date("2026-08-31"), valor("900.00")),
					tuple(date("2026-09-05"), valor("5000.00")), tuple(date("2026-09-30"), valor("5000.57")),
					tuple(date("2026-10-02"), valor("4700.57")));
	}

	@Test
	void theBookGoesMonthByMonthChainingTheBalances() {
		assertThat(activity(List.of()).months())
			.extracting(MonthBook::period, MonthBook::opening, MonthBook::income, MonthBook::outflow, MonthBook::closing)
			.containsExactly(
					tuple(YearMonth.of(2026, 8), valor("1000.00"), valor("0.00"), valor("100.00"), valor("900.00")),
					tuple(YearMonth.of(2026, 9), valor("900.00"), valor("4100.57"), valor("0.00"), valor("5000.57")),
					tuple(YearMonth.of(2026, 10), valor("5000.57"), valor("0.00"), valor("300.00"), valor("4700.57")));
	}

	@Test
	void incomeAndOutflowOnTheSameDayAreNotNetted() {
		AccountActivity activity = AccountActivity.of(corrente, List.of(opening("100.00", "2026-10-01"),
				received("4094.53", "2026-10-06", salario), spent("296.08", "2026-10-06")), List.of(), TODAY, Map.of());

		assertThat(activity.months()).extracting(MonthBook::income, MonthBook::outflow, MonthBook::closing)
			.containsExactly(tuple(valor("4094.53"), valor("296.08"), valor("3898.45")));
	}

	@Test
	void aReversalWithinTheMonthIsNeitherIncomeNorOutflow() {
		Transaction estorno = umaPendente(corrente, "-23.98", date("2026-10-03"))
			.join(umaPendente(corrente, "23.98", date("2026-10-07")), ClassificationSource.AUTO);

		AccountActivity activity = AccountActivity.of(corrente,
				List.of(opening("100.00", "2026-10-01"), spent("10.00", "2026-10-03"), estorno), List.of(), TODAY,
				Map.of());

		assertThat(activity.months()).extracting(MonthBook::income, MonthBook::outflow, MonthBook::closing)
			.containsExactly(tuple(valor("0.00"), valor("10.00"), valor("90.00")));
	}

	@Test
	void aReversalAcrossMonthsShowsEachSideInItsMonth() {
		Transaction estorno = umaPendente(corrente, "-23.98", date("2026-08-31"))
			.join(umaPendente(corrente, "23.98", date("2026-09-02")), ClassificationSource.AUTO);

		AccountActivity activity = AccountActivity.of(corrente, List.of(opening("100.00", "2026-08-01"), estorno),
				List.of(), TODAY, Map.of());

		assertThat(activity.months())
			.extracting(MonthBook::period, MonthBook::opening, MonthBook::income, MonthBook::outflow, MonthBook::closing)
			.containsExactly(
					tuple(YearMonth.of(2026, 8), valor("100.00"), valor("0.00"), valor("23.98"), valor("76.02")),
					tuple(YearMonth.of(2026, 9), valor("76.02"), valor("23.98"), valor("0.00"), valor("100.00")));
	}

	@Test
	void theCurveAndTheBookUseTheEntryDateNotTheOperationDate() {
		Transaction bought = umaPendente(corrente, "-50.00", date("2026-08-31")).classify(mercado,
				ClassificationSource.MANUAL);
		Entry fact = bought.facts().getFirst();
		Transaction postedLater = bought.reviseFact(fact.id(), umFato(corrente, "-50.00", date("2026-09-01")),
				A_CLASSIFICAR);

		AccountActivity activity = AccountActivity.of(corrente, List.of(opening("100.00", "2026-08-01"), postedLater),
				List.of(), TODAY, Map.of());

		assertThat(activity.months()).extracting(MonthBook::period, MonthBook::outflow)
			.contains(tuple(YearMonth.of(2026, 8), valor("0.00")), tuple(YearMonth.of(2026, 9), valor("50.00")));
	}

	@Test
	void removedEntriesStayOut() {
		Transaction tx = spent("80.00", "2026-08-10");
		Transaction removed = tx.reviseFact(tx.facts().getFirst().id(),
				umFato(corrente, "-80.00", date("2026-08-10"), EntryStatus.REMOVED), A_CLASSIFICAR);

		AccountActivity activity = AccountActivity.of(corrente, List.of(opening("100.00", "2026-08-01"), removed),
				List.of(), TODAY, Map.of());

		assertThat(activity.balance()).isEqualTo(valor("100.00"));
		assertThat(activity.months().getFirst().outflow()).isEqualTo(valor("0.00"));
	}

	@Test
	void theLastAnchorShowsTheDivergenceAndTheCoverageMarksTheMonths() {
		AccountActivity matching = activity(List.of(check("2026-10-09", "4700.57", txs)));
		AccountActivity diverging = activity(List.of(check("2026-10-09", "4710.57", txs)));

		assertThat(matching.lastAnchor().matches()).isTrue();
		assertThat(matching.months()).extracting(MonthBook::coverage)
			.containsExactly(CoverageLevel.PARTIAL, CoverageLevel.COVERED, CoverageLevel.COVERED);
		assertThat(diverging.lastAnchor().difference()).isEqualTo(valor("10.00"));
		assertThat(diverging.coverage()).isEmpty();
		assertThat(diverging.months()).extracting(MonthBook::coverage).containsOnly(CoverageLevel.NONE);
	}

	@Test
	void highlightsAreTheIncomeThatIsNotYieldAndTheExtraordinary() {
		Transaction bateria = spent("9459.00", "2026-09-12").withExtraordinary(true);
		List<Transaction> withBateria = new java.util.ArrayList<>(txs);
		withBateria.add(bateria);

		AccountActivity activity = AccountActivity.of(corrente, withBateria, List.of(), TODAY,
				Map.of(bateria.id(), "Bateria"));

		assertThat(activity.highlights()).extracting(Highlight::name, Highlight::amount, Highlight::extraordinary)
			.containsExactly(tuple("PIX 4100.00", valor("4100.00"), false), tuple("Bateria", valor("-9459.00"), true));
	}

	@Test
	void aLiabilityShowsItsBalanceInTheSignOfItsClass() {
		Account cartao = umCartao();
		Transaction compra = umaPendente(cartao, "-120.00", date("2026-09-10")).classify(mercado,
				ClassificationSource.MANUAL);

		AccountActivity activity = AccountActivity.of(cartao, List.of(compra), List.of(), TODAY, Map.of());

		assertThat(activity.balance()).isEqualTo(valor("120.00"));
		assertThat(activity.days().getLast().balance()).isEqualTo(valor("120.00"));
		assertThat(activity.highlights()).as("a compra no cartão não é entrada").isEmpty();
	}

	@Test
	void anIncomeIsWhatComesIntoTheAccountWhateverItsClass() {
		Account cartao = umCartao();
		Transaction estorno = umaPendente(cartao, "80.00", date("2026-09-12")).classify(mercado,
				ClassificationSource.MANUAL);

		AccountActivity activity = AccountActivity.of(cartao, List.of(estorno), List.of(), TODAY, Map.of());

		assertThat(activity.highlights()).extracting(Highlight::amount).containsExactly(valor("-80.00"));
	}

	@Test
	void anAccountWithoutEntriesIsEmpty() {
		AccountActivity activity = AccountActivity.of(corrente, List.of(), List.of(), TODAY, Map.of());

		assertThat(activity.balance()).isEqualTo(valor("0.00"));
		assertThat(activity.days()).isEmpty();
		assertThat(activity.months()).isEmpty();
		assertThat(activity.lastAnchor()).isNull();
	}

	@Test
	void highlightsComeInDateOrderWhateverTheOrderOfTheTransactions() {
		Transaction late = spent("100.00", "2026-10-05").withExtraordinary(true);
		Transaction early = spent("200.00", "2026-08-05").withExtraordinary(true);
		Transaction middle = spent("300.00", "2026-09-05").withExtraordinary(true);

		AccountActivity activity = AccountActivity.of(corrente, List.of(late, early, middle), List.of(), TODAY,
				Map.of());

		assertThat(activity.highlights()).extracting(Highlight::date)
			.containsExactly(date("2026-08-05"), date("2026-09-05"), date("2026-10-05"));
	}

	@Test
	void theLastAnchorIsTheOneWithTheLatestDate() {
		BalanceCheck early = check("2026-09-30", "3700.57", txs);
		BalanceCheck late = check("2026-10-09", "4700.57", txs);

		assertThat(activity(List.of(late, early)).lastAnchor()).isSameAs(late);
		assertThat(activity(List.of(early, late)).lastAnchor()).isSameAs(late);
		assertThat(activity(List.of()).lastAnchor()).isNull();
	}
}
