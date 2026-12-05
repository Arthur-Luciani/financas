package dev.financas.insights.application.overview;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.application.coverage.CoverageReader.AccountCoverage;
import dev.financas.insights.domain.overview.AccountState;
import dev.financas.insights.domain.overview.Overview;
import dev.financas.insights.domain.overview.PendingMonth;

/**
 * Caso de uso: o "A fazer" que a casca do app mostra o tempo todo, com os meses que existem. O estado
 * das conexões fica nas Fontes ({@code GET /api/connections}); aqui a falta de dados sai das âncoras
 * do Livro (ADR-0019).
 */
@Component
public class GetOverviewUseCase {

	private final CoverageReader coverage;

	private final PendingMonthRepository pending;

	public GetOverviewUseCase(CoverageReader coverage, PendingMonthRepository pending) {
		this.coverage = coverage;
		this.pending = pending;
	}

	public Overview overview() {
		List<AccountCoverage> accounts = coverage.accounts();
		List<AccountState> states = accounts.stream()
			.map(account -> new AccountState(account.account(), account.lastAnchor(),
					account.hasTransactions()))
			.toList();
		// as transações das contas acompanhadas (toda transação tem um fato numa delas), agregadas por mês no banco
		List<PendingMonth> toReview = pending
			.pendingMonths(accounts.stream().map(account -> account.account().id()).toList());
		return Overview.of(coverage.months(accounts), toReview, states, coverage.today());
	}
}
