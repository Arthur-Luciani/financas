package dev.financas.insights.application.account;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.insights.application.Names;
import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.application.coverage.CoverageReader.AccountCoverage;
import dev.financas.insights.domain.account.AccountActivity;
import dev.financas.insights.domain.account.NetWorth;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Transaction;

/** Casos de uso da tela Conta: o patrimônio com o resumo de cada conta, e o detalhe de uma conta. */
@Component
public class GetAccountActivityUseCase {

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final CoverageReader coverage;

	private final Names names;

	public GetAccountActivityUseCase(AccountRepository accounts, TransactionRepository transactions,
			CoverageReader coverage, Names names) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.coverage = coverage;
		this.names = names;
	}

	/**
	 * Uma conta acompanhada no patrimônio, com os saldos no sinal da classe.
	 *
	 * @param lastAnchor a âncora mais recente, conferida; nula se não há
	 */
	public record AccountSummary(Account account, BigDecimal balance, BigDecimal balanceWithPending,
			BalanceCheck lastAnchor, List<DateRange> coverage) {
	}

	/**
	 * Os saldos de uma data, conta a conta, e o patrimônio.
	 *
	 * @param date o dia dos saldos
	 */
	public record NetWorthView(LocalDate date, NetWorth netWorth, List<AccountSummary> accounts) {
	}

	/** O patrimônio no fim do dia (hoje, sem {@code date}) e cada conta acompanhada. */
	public NetWorthView netWorth(LocalDate date) {
		LocalDate day = date != null ? date : coverage.today();
		Map<Account, BigDecimal> balances = new LinkedHashMap<>();
		List<AccountSummary> summaries = coverage.accounts().stream().map(account -> {
			long id = account.account().id();
			BigDecimal posted = transactions.balance(id, day, BalanceMode.POSTED);
			balances.put(account.account(), posted);
			return new AccountSummary(account.account(), account.account().klass().toNormal(posted),
					account.account().klass().toNormal(transactions.balance(id, day, BalanceMode.WITH_PENDING)),
					account.lastAnchor(), account.ranges());
		}).toList();
		return new NetWorthView(day, NetWorth.of(balances), summaries);
	}

	/**
	 * A curva, o livro mês a mês e os destaques de uma conta acompanhada.
	 *
	 * @throws java.util.NoSuchElementException se a conta não existe
	 * @throws IllegalArgumentException         se ela não é acompanhada
	 */
	public AccountActivity activity(long accountId) {
		Account account = accounts.findExisting(accountId);
		if (!account.ref().isTracked()) {
			throw new IllegalArgumentException("\"" + account.name() + "\" não é uma conta acompanhada");
		}
		AccountCoverage read = coverage.of(account);
		List<Transaction> ofTheAccount = transactions.findByAccount(account.id());
		return AccountActivity.of(account, ofTheAccount, read.checks(), coverage.today(), names.of(ofTheAccount));
	}
}
