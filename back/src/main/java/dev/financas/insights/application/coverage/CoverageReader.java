package dev.financas.insights.application.coverage;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.balance.BalanceAssertionRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.Coverage;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Lê a cobertura das contas acompanhadas (ADR-0014, item 11; ADR-0019): as âncoras de cada uma,
 * conferidas pelos lançamentos, e os intervalos cobertos.
 */
@Component
public class CoverageReader {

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
	 * @param transactions as transações com lançamento na conta
	 * @param checks       as âncoras, por data, conferidas
	 * @param ranges       os intervalos cobertos
	 */
	public record AccountCoverage(Account account, List<Transaction> transactions, List<BalanceCheck> checks,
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
		return accounts.findAll().stream().filter(account -> account.ref().isTracked()).map(this::of).toList();
	}

	public AccountCoverage of(Account account) {
		List<Transaction> all = transactions.findByAccount(account.id());
		List<BalanceCheck> checks = anchors.findByAccount(account.id())
			.stream()
			.map(anchor -> BalanceCheck.of(anchor, all))
			.toList();
		return new AccountCoverage(account, all, checks, Coverage.of(checks, Coverage.startOfData(account.id(), all)));
	}

	/** A cobertura por mês, juntando as contas. */
	public MonthCoverage months() {
		return months(accounts());
	}

	public MonthCoverage months(List<AccountCoverage> coverages) {
		return MonthCoverage.of(coverages.stream().map(AccountCoverage::ranges).toList(), today());
	}
}
