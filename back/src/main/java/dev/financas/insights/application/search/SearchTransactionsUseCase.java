package dev.financas.insights.application.search;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.insights.application.Names;
import dev.financas.insights.application.search.SearchRepository.Counter;
import dev.financas.insights.application.search.SearchRepository.Scope;
import dev.financas.insights.domain.month.Spending;
import dev.financas.insights.domain.search.SearchLabels;
import dev.financas.insights.domain.search.TransactionFilter;
import dev.financas.insights.domain.search.TransactionSearch;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Transaction;

/** Caso de uso: a tela Transações, o período pela data da operação com busca e filtros. */
@Component
public class SearchTransactionsUseCase {

	/** O período mais longo de uma busca. */
	static final int MAX_DAYS = 400;

	/** O tamanho da página da busca sem período, quando não pedido (o {@code PAGE_SIZE} do front). */
	public static final int PAGE_SIZE = 50;

	/** A maior página que se pede. */
	static final int MAX_PAGE = 200;

	/** Quantas transações por lote, quando a busca ou a natureza ficam no Java. */
	static final int LOT = 200;

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final SearchRepository search;

	private final Names names;

	public SearchTransactionsUseCase(TransactionRepository transactions, AccountRepository accounts,
			SearchRepository search, Names names) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.search = search;
		this.names = names;
	}

	/**
	 * O resultado de uma busca de transações, com os rótulos de cada uma.
	 *
	 * @param search as encontradas (sem período, só as da página) e o gasto de todas as encontradas
	 * @param total  quantas foram encontradas (sem período, além da página)
	 * @param labels o nome e o favorecido resolvidos de cada transação devolvida
	 */
	public record Found(TransactionSearch search, int total, Map<Long, SearchLabels> labels) {
	}

	/** A página da busca sem período: a partir de {@code offset}, até {@code limit}. */
	public record Page(int offset, int limit) {

		public static final Page FIRST = new Page(0, PAGE_SIZE);

		public Page {
			if (offset < 0) {
				throw new IllegalArgumentException("A página começa em zero ou depois");
			}
			if (limit < 1 || limit > MAX_PAGE) {
				throw new IllegalArgumentException("A página tem de 1 a " + MAX_PAGE + " transações");
			}
		}
	}

	public Found search(LocalDate from, LocalDate to, TransactionFilter filter) {
		return search(from, to, filter, Page.FIRST);
	}

	/**
	 * Sem período, só com o filtro de favorecido ou de contrapartida (a conta a receber de um devedor, por
	 * exemplo): tudo o que é dele, de qualquer data, uma página por vez (ADR-0052, item 6), com o total e o gasto de
	 * todas. Com período, o período inteiro, e a página não se aplica.
	 */
	public Found search(LocalDate from, LocalDate to, TransactionFilter filter, Page page) {
		if (from == null && to == null && (filter.payeeId() != null || filter.categoryId() != null)) {
			Scope scope = new Scope(filter.payeeId(), filter.categoryId(), filter.pending(), filter.extraordinary());
			return filter.query() == null && filter.nature() == null && !filter.provisional() ? inTheDatabase(scope, page)
					: inLots(scope, filter, page);
		}
		List<Transaction> txs = inPeriod(from, to);
		Map<Long, SearchLabels> labels = labels(txs);
		TransactionSearch found = TransactionSearch.of(txs, filter, accountsOf(txs), labels);
		return new Found(found, found.transactions().size(), labels);
	}

	/** O filtro inteiro no banco: a página, o total e as contrapartidas do gasto. */
	private Found inTheDatabase(Scope scope, Page page) {
		List<Transaction> txs = transactions.findByIds(search.findIds(scope, page.offset(), page.limit()));
		BigDecimal spent = Money.ZERO;
		for (Counter counter : search.spendingCounters(scope)) {
			if (Spending.counts(counter.account(), counter.amount())) {
				spent = spent.add(counter.amount());
			}
		}
		return new Found(new TransactionSearch(txs, spent), search.count(scope), labels(txs));
	}

	/**
	 * A busca por texto, a natureza ou só as não efetivadas no banco ficam no Java ({@link TransactionSearch}): as transações do filtro do banco
	 * passam em lotes, e só a página fica.
	 */
	private Found inLots(Scope scope, TransactionFilter filter, Page page) {
		List<Transaction> kept = new ArrayList<>();
		Map<Long, SearchLabels> keptLabels = new HashMap<>();
		BigDecimal spent = Money.ZERO;
		int total = 0;
		for (int offset = 0;; offset += LOT) {
			List<Long> ids = search.findIds(scope, offset, LOT);
			List<Transaction> lot = transactions.findByIds(ids);
			Map<Long, SearchLabels> labels = labels(lot);
			TransactionSearch found = TransactionSearch.of(lot, filter, accountsOf(lot), labels);
			for (Transaction tx : found.transactions()) {
				if (total >= page.offset() && total < (long) page.offset() + page.limit()) {
					kept.add(tx);
					keptLabels.put(tx.id(), labels.get(tx.id()));
				}
				total++;
			}
			spent = spent.add(found.spent());
			if (ids.size() < LOT) {
				break;
			}
		}
		return new Found(new TransactionSearch(kept, spent), total, keptLabels);
	}

	/** As contas de contrapartida das transações (não o plano inteiro): é nelas que a busca olha a categoria. */
	private List<Account> accountsOf(Collection<Transaction> txs) {
		Set<Long> ids = new HashSet<>();
		for (Transaction tx : txs) {
			tx.counters().forEach(counter -> ids.add(counter.account().id()));
		}
		return accounts.findByIds(ids);
	}

	private Map<Long, SearchLabels> labels(Collection<Transaction> txs) {
		Map<Long, SearchLabels> labels = new HashMap<>();
		Map<Long, Resolution> resolutions = names.resolutions(txs);
		resolutions.forEach((id, resolution) -> labels.put(id, new SearchLabels(resolution.name(),
				resolution.nameSource().name(), resolution.payeeName(), resolution.payeeId())));
		return labels;
	}

	private List<Transaction> inPeriod(LocalDate from, LocalDate to) {
		if (from == null || to == null) {
			throw new IllegalArgumentException("Informe o período");
		}
		if (to.isBefore(from)) {
			throw new IllegalArgumentException("O período termina antes de começar");
		}
		if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
			throw new IllegalArgumentException("O período vai até " + MAX_DAYS + " dias");
		}
		return transactions.findByPeriod(from, to, null);
	}
}
