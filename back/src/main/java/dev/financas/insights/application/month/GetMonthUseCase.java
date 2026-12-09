package dev.financas.insights.application.month;

import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.insights.application.Names;
import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.domain.coverage.CoverageLevel;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/** Caso de uso: o Mês, "para onde foi" o dinheiro, com a cobertura do mês. */
@Component
public class GetMonthUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final Names names;

	private final CoverageReader coverage;

	public GetMonthUseCase(TransactionRepository transactions, AccountRepository accounts, Names names,
			CoverageReader coverage) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.names = names;
		this.coverage = coverage;
	}

	/**
	 * O resumo do mês com a cobertura dele.
	 *
	 * @param coverage quanto do mês tem lançamentos conferidos
	 */
	public record MonthView(MonthSummary summary, CoverageLevel coverage) {
	}

	public MonthView month(YearMonth period) {
		return new MonthView(summary(period), coverage.months().of(period));
	}

	/** O resumo do mês, pela data da operação. */
	public MonthSummary summary(YearMonth period) {
		List<Transaction> txs = transactions.findByPeriod(period.atDay(1), period.atEndOfMonth(), null);
		return MonthSummary.of(period, txs, accounts.findByIds(MonthSummary.accountIds(txs)), names.of(txs));
	}
}
