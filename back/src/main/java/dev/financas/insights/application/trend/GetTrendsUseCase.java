package dev.financas.insights.application.trend;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.insights.application.Names;
import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.insights.domain.trend.PayeeKey;
import dev.financas.insights.domain.trend.Trends;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: o gasto numa janela de meses (ADR-0013). Cada mês é o mesmo resumo do Mês, com as
 * transações lidas de uma vez para a janela inteira.
 */
@Component
public class GetTrendsUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final Names names;

	private final CoverageReader coverage;

	public GetTrendsUseCase(TransactionRepository transactions, AccountRepository accounts, Names names,
			CoverageReader coverage) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.names = names;
		this.coverage = coverage;
	}

	/**
	 * Monta as tendências dos últimos meses até o mês dado.
	 *
	 * @param to     o último mês da janela; nulo para o último mês com dado
	 * @param months quantos meses (de 1 a {@value Trends#MAX_MONTHS})
	 */
	public Trends trends(YearMonth to, int months) {
		MonthCoverage covered = coverage.months();
		List<YearMonth> window = Trends.window(to, months, covered);
		if (window.isEmpty()) {
			return new Trends(List.of(), List.of());
		}
		List<Transaction> txs = transactions.findByPeriod(window.getFirst().atDay(1), window.getLast().atEndOfMonth(),
				null);
		Map<Long, Resolution> resolutions = names.resolutions(txs);
		Map<Long, String> nameOf = Names.of(resolutions);
		Map<Long, PayeeKey> payees = new HashMap<>();
		resolutions.forEach((id, resolution) -> {
			String payee = resolution.payeeName() != null ? resolution.payeeName() : resolution.name();
			payees.put(id, new PayeeKey(resolution.payeeId(), payee));
		});
		List<Account> chart = accounts.findByIds(MonthSummary.accountIds(txs));
		Map<YearMonth, List<Transaction>> byMonth = new HashMap<>();
		txs.forEach(tx -> byMonth.computeIfAbsent(YearMonth.from(tx.date()), month -> new ArrayList<>()).add(tx));
		Map<YearMonth, MonthSummary> summaries = new HashMap<>();
		byMonth.forEach((month, monthTxs) -> summaries.put(month, MonthSummary.of(month, monthTxs, chart, nameOf)));
		return Trends.of(window, covered, summaries, payees);
	}
}
