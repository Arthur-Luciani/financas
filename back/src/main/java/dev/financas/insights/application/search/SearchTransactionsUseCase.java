package dev.financas.insights.application.search;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.insights.application.Names;
import dev.financas.insights.domain.search.SearchLabels;
import dev.financas.insights.domain.search.TransactionFilter;
import dev.financas.insights.domain.search.TransactionSearch;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/** Caso de uso: a tela Transações, o período pela data da operação com busca e filtros. */
@Component
public class SearchTransactionsUseCase {

	/** O período mais longo de uma busca. */
	static final int MAX_DAYS = 400;

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final Names names;

	public SearchTransactionsUseCase(TransactionRepository transactions, AccountRepository accounts, Names names) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.names = names;
	}

	/**
	 * O resultado de uma busca de transações, com os rótulos de cada uma.
	 *
	 * @param labels o nome e o favorecido resolvidos de cada transação encontrada
	 */
	public record Found(TransactionSearch search, Map<Long, SearchLabels> labels) {
	}

	/**
	 * Sem período, só com o filtro de favorecido ou de contrapartida (a conta a receber de um devedor, por
	 * exemplo): tudo o que é dele, de qualquer data.
	 */
	public Found search(LocalDate from, LocalDate to, TransactionFilter filter) {
		List<Transaction> txs;
		if (from == null && to == null && (filter.payeeId() != null || filter.categoryId() != null)) {
			txs = transactions.findAll();
		}
		else {
			txs = inPeriod(from, to);
		}
		Map<Long, SearchLabels> labels = new HashMap<>();
		Map<Long, Resolution> resolutions = names.resolutions(txs);
		resolutions.forEach((id, resolution) -> labels.put(id,
				new SearchLabels(resolution.name(), resolution.nameSource().name(), resolution.payeeName(), resolution.payeeId())));
		return new Found(TransactionSearch.of(txs, filter, accounts.findAll(), labels), labels);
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
