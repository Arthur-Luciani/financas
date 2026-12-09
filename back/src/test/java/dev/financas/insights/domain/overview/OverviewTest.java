package dev.financas.insights.domain.overview;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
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

import org.junit.jupiter.api.Test;

import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O "A fazer" (porte do {@code GetOverviewUseCase} do v0): os meses que existem saem da cobertura, não
 * dos extratos; "a importar" vira conta sem dados desde uma data e divergência de saldo.
 */
class OverviewTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account mercado = umaCategoria("Mercado");

	private final MonthCoverage coverage = MonthCoverage
		.of(List.of(List.of(new DateRange(LocalDate.parse("2026-08-03"), LocalDate.parse("2026-10-09")))), TODAY);

	private static BalanceCheck check(Account account, String date, String balance, String computed) {
		return new BalanceCheck(new BalanceAssertion(account.id(), LocalDate.parse(date), valor(balance), null),
				valor(computed));
	}

	@Test
	void theMonthsThatExistComeFromTheCoverage() {
		Overview overview = Overview.of(coverage, List.of(), List.of(), TODAY);

		assertThat(overview.months()).extracting(MonthStatus::period, MonthStatus::coverage)
			.containsExactly(tuple(YearMonth.of(2026, 8), CoverageLevel.PARTIAL),
					tuple(YearMonth.of(2026, 9), CoverageLevel.COVERED),
					tuple(YearMonth.of(2026, 10), CoverageLevel.COVERED));
		assertThat(overview.lastMonth()).isEqualTo(YearMonth.of(2026, 10));
	}

	@Test
	void toReviewIsPerMonthWithTheOutflow() {
		Transaction removed = umaPendente(corrente, "-7.00", LocalDate.parse("2026-09-03"));
		removed = removed.reviseFact(removed.facts().getFirst().id(),
				umFato(corrente, "-7.00", LocalDate.parse("2026-09-03"), EntryStatus.REMOVED), A_CLASSIFICAR);
		List<Transaction> txs = List.of(umaPendente(corrente, "-30.00", LocalDate.parse("2026-08-05")),
				umaPendente(corrente, "40.00", LocalDate.parse("2026-08-06")),
				umaPendente(corrente, "-12.50", LocalDate.parse("2026-09-01")),
				umaPendente(corrente, "-20.00", LocalDate.parse("2026-09-02")).classify(mercado,
						ClassificationSource.MANUAL),
				removed);

		Overview overview = Overview.of(coverage, Overview.toReview(txs), List.of(), TODAY);

		assertThat(overview.toReview()).extracting(PendingMonth::period, PendingMonth::count, PendingMonth::outflow)
			.containsExactly(tuple(YearMonth.of(2026, 8), 2, valor("30.00")),
					tuple(YearMonth.of(2026, 9), 1, valor("12.50")));
	}

	@Test
	void anAccountWhoseLastAnchorIsOlderThanThreeDaysHasNoDataSinceThen() {
		List<AccountState> accounts = List.of(new AccountState(corrente, check(corrente, "2026-10-09", "10.00", "10.00"), true),
				new AccountState(poupanca, check(poupanca, "2026-10-06", "10.00", "10.00"), true));

		Overview overview = Overview.of(coverage, List.of(), accounts, TODAY);

		assertThat(overview.stale()).extracting(StaleAccount::accountId, StaleAccount::since)
			.containsExactly(tuple(poupanca.id(), LocalDate.parse("2026-10-06")));
	}

	@Test
	void anAccountWithEntriesAndNoAnchorWasNeverChecked() {
		Account cartao = umCartao();
		List<AccountState> accounts = List.of(new AccountState(cartao, null, true),
				new AccountState(poupanca, null, false), new AccountState(corrente.close(LocalDate.parse("2026-01-31")),
						check(corrente, "2026-01-31", "0.00", "0.00"), true));

		Overview overview = Overview.of(coverage, List.of(), accounts, TODAY);

		assertThat(overview.stale()).extracting(StaleAccount::accountId, StaleAccount::since)
			.containsExactly(tuple(cartao.id(), null));
	}

	@Test
	void theLastAnchorThatDoesNotMatchIsADivergence() {
		List<AccountState> accounts = List.of(
				new AccountState(corrente, check(corrente, "2026-10-09", "1010.00", "1000.00"), true),
				new AccountState(poupanca, check(poupanca, "2026-10-09", "500.00", "500.00"), true));

		Overview overview = Overview.of(coverage, List.of(), accounts, TODAY);

		assertThat(overview.divergences()).extracting(Divergence::accountId, Divergence::date, Divergence::difference)
			.containsExactly(tuple(corrente.id(), LocalDate.parse("2026-10-09"), valor("10.00")));
	}

	@Test
	void aClosedAccountNeedsNoAttention() {
		Account encerrada = corrente.close(LocalDate.parse("2026-09-30"));
		List<AccountState> accounts = List.of(
				new AccountState(encerrada, check(encerrada, "2026-09-30", "10.00", "0.00"), true));

		Overview overview = Overview.of(coverage, List.of(), accounts, TODAY);

		assertThat(overview.divergences()).isEmpty();
		assertThat(overview.stale()).isEmpty();
	}
}
