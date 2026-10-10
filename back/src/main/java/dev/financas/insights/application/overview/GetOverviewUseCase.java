package dev.financas.insights.application.overview;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.application.coverage.CoverageReader.AccountCoverage;
import dev.financas.insights.domain.overview.AccountState;
import dev.financas.insights.domain.overview.Overview;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: o "A fazer" que a casca do app mostra o tempo todo, com os meses que existem. O estado
 * das conexões fica nas Fontes ({@code GET /api/connections}); aqui a falta de dados sai das âncoras
 * do Livro (ADR-0019).
 */
@Component
public class GetOverviewUseCase {

	private final CoverageReader coverage;

	public GetOverviewUseCase(CoverageReader coverage) {
		this.coverage = coverage;
	}

	public Overview overview() {
		List<AccountCoverage> accounts = coverage.accounts();
		List<AccountState> states = accounts.stream()
			.map(account -> new AccountState(account.account(), account.lastAnchor(),
					!account.transactions().isEmpty()))
			.toList();
		// toda transação tem um fato numa conta acompanhada: as lidas por conta são todas
		Map<Long, Transaction> all = new LinkedHashMap<>();
		accounts.forEach(account -> account.transactions().forEach(tx -> all.putIfAbsent(tx.id(), tx)));
		return Overview.of(coverage.months(accounts), all.values(), states, coverage.today());
	}
}
