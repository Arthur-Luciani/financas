package dev.financas.insights.domain.overview;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * O "A fazer", que a casca do app mostra o tempo todo (porte do {@code GetOverviewUseCase} do v0): os
 * meses que existem e o que pede atenção. Com o Livro, "a importar" deixa de existir: os meses saem
 * da cobertura (ADR-0014, item 11) e a falta de dados aparece por conta, pela última âncora (ADR-0019).
 *
 * @param months      do primeiro mês com dado até o corrente
 * @param lastMonth   o último mês com dado; nulo sem nenhum
 * @param toReview    os meses com transações em "A classificar", em ordem
 * @param stale       as contas acompanhadas sem âncora há mais de {@value #STALE_AFTER_DAYS} dias (ou
 *                    nunca conferidas)
 * @param divergences as contas abertas cuja última âncora não bate
 */
public record Overview(List<MonthStatus> months, @Nullable YearMonth lastMonth, List<PendingMonth> toReview,
		List<StaleAccount> stale, List<Divergence> divergences) {

	/** Mais dias que isso sem âncora nova é conta parada: a folga da cobertura. */
	public static final int STALE_AFTER_DAYS = MonthCoverage.GRACE_DAYS;

	public Overview {
		months = List.copyOf(months);
		toReview = List.copyOf(toReview);
		stale = List.copyOf(stale);
		divergences = List.copyOf(divergences);
	}

	/**
	 * Monta a visão geral do que precisa de atenção.
	 *
	 * @param toReview os meses com pendente, por mês (agregados no banco; {@link #toReview(Collection)} é a conta
	 *                 em Java)
	 * @param accounts as contas acompanhadas
	 */
	public static Overview of(MonthCoverage coverage, List<PendingMonth> toReview, Collection<AccountState> accounts,
			LocalDate today) {
		List<MonthStatus> months = coverage.months()
			.stream()
			.map(month -> new MonthStatus(month, coverage.of(month)))
			.toList();
		return new Overview(months, coverage.last().orElse(null), toReview, stale(accounts, today),
				divergences(accounts));
	}

	/**
	 * Os meses com pendente entre as transações: as que têm contrapartida não removida em "A classificar", quantas por
	 * mês e a soma das saídas nela. É a referência do que o banco agrega.
	 */
	public static List<PendingMonth> toReview(Collection<Transaction> transactions) {
		Map<YearMonth, int[]> counts = new TreeMap<>();
		Map<YearMonth, BigDecimal> outflows = new TreeMap<>();
		for (Transaction tx : transactions) {
			List<Entry> suspense = tx.counters()
				.stream()
				.filter(entry -> entry.status() != EntryStatus.REMOVED
						&& entry.account().isSystem(SystemAccount.SUSPENSE))
				.toList();
			if (suspense.isEmpty()) {
				continue;
			}
			YearMonth month = YearMonth.from(tx.date());
			counts.computeIfAbsent(month, key -> new int[1])[0]++;
			BigDecimal outflow = suspense.stream()
				.map(Entry::amount)
				.filter(amount -> amount.signum() > 0)
				.reduce(Money.ZERO, BigDecimal::add);
			outflows.merge(month, outflow, BigDecimal::add);
		}
		List<PendingMonth> result = new ArrayList<>();
		counts.forEach((month, count) -> result.add(new PendingMonth(month, count[0], outflows.get(month))));
		return result;
	}

	private static List<StaleAccount> stale(Collection<AccountState> accounts, LocalDate today) {
		List<StaleAccount> result = new ArrayList<>();
		for (AccountState state : accounts) {
			if (!state.account().ref().isTracked() || state.account().closedOn() != null) {
				continue;
			}
			BalanceCheck last = state.lastAnchor();
			if (last == null && state.hasEntries()) {
				result.add(new StaleAccount(state.account().id(), state.account().name(), null));
			}
			else if (last != null && last.assertion().date().isBefore(today.minusDays(STALE_AFTER_DAYS))) {
				result.add(new StaleAccount(state.account().id(), state.account().name(), last.assertion().date()));
			}
		}
		return result;
	}

	private static List<Divergence> divergences(Collection<AccountState> accounts) {
		List<Divergence> result = new ArrayList<>();
		for (AccountState state : accounts) {
			BalanceCheck last = state.lastAnchor();
			if (state.account().closedOn() == null && last != null && !last.matches()) {
				result.add(new Divergence(state.account().id(), state.account().name(), last.assertion().date(),
						last.assertion().balance(), last.computed(), last.difference()));
			}
		}
		return result;
	}
}
