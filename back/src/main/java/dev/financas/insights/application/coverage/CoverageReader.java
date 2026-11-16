package dev.financas.insights.application.coverage;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.balance.BalanceAssertionRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.Coverage;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.balance.BalanceMode;

/**
 * Lê a cobertura das contas acompanhadas (ADR-0014, item 11; ADR-0019): as âncoras de cada uma,
 * conferidas pelos lançamentos, e os intervalos cobertos.
 */
@Component
public class CoverageReader {

	/** Os tipos de conta acompanhadas (as de um fato). */
	private static final List<AccountType> TRACKED = Arrays.stream(AccountType.values())
		.filter(AccountType::isTracked)
		.toList();

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final BalanceAssertionRepository anchors;

	private final Clock clock;

	public CoverageReader(AccountRepository accounts, TransactionRepository transactions,
			BalanceAssertionRepository anchors, Clock clock) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.anchors = anchors;
		this.clock = clock;
	}

	/**
	 * Uma conta acompanhada e o que se sabe da conferência dela.
	 *
	 * @param hasTransactions se alguma transação tem lançamento na conta
	 * @param checks          as âncoras, por data, conferidas
	 * @param ranges          os intervalos cobertos
	 */
	public record AccountCoverage(Account account, boolean hasTransactions, List<BalanceCheck> checks,
			List<DateRange> ranges) {

		/** A âncora mais recente; nula se não há. */
		public BalanceCheck lastAnchor() {
			return checks.stream().max(Comparator.comparing(check -> check.assertion().date())).orElse(null);
		}
	}

	public LocalDate today() {
		return LocalDate.now(clock);
	}

	/** As contas acompanhadas (inclusive as encerradas), por posição. */
	public List<AccountCoverage> accounts() {
		return accounts.findByTypes(TRACKED).stream().map(this::of).toList();
	}

	/**
	 * A cobertura da conta sem trazer as transações dela (#558, etapa 3): o saldo de cada âncora e o primeiro dia
	 * agregados no banco, como {@code BalanceCheck.of} e {@code Coverage.startOfData} os contam.
	 */
	public AccountCoverage of(Account account) {
		List<BalanceAssertion> assertions = anchors.findByAccount(account.id());
		Map<LocalDate, BigDecimal> computed = transactions.balances(account.id(),
				assertions.stream().map(BalanceAssertion::date).toList(), BalanceMode.POSTED);
		List<BalanceCheck> checks = assertions.stream()
			.map(anchor -> new BalanceCheck(anchor, computed.get(anchor.date())))
			.toList();
		LocalDate start = transactions.firstPostedOn(account.id()).orElse(null);
		// o lançamento removido não dá o início, mas a transação dele continua na conta
		boolean hasTransactions = start != null || transactions.hasEntries(account.id());
		return new AccountCoverage(account, hasTransactions, checks, Coverage.of(checks, start));
	}

	/** A cobertura por mês, juntando as contas. */
	public MonthCoverage months() {
		return months(accounts());
	}

	public MonthCoverage months(List<AccountCoverage> coverages) {
		return MonthCoverage.of(coverages.stream().map(AccountCoverage::ranges).toList(), today());
	}
}
