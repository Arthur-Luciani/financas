package dev.financas.insights.domain.search;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.financas.insights.domain.month.Spending;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.NaturePart;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * As transações que passam nos filtros da tela Transações (porte do filtro do v0) e o gasto entre
 * elas, pela regra do Mês.
 *
 * @param transactions na ordem recebida
 * @param spent        o gasto das que passaram (positivo)
 */
public record TransactionSearch(List<Transaction> transactions, BigDecimal spent) {

	public TransactionSearch {
		transactions = List.copyOf(transactions);
	}

	/**
	 * Busca as transações que passam no filtro.
	 *
	 * @param accounts o plano de contas (para as subcategorias)
	 * @param labels   o nome e o favorecido resolvidos de cada transação
	 */
	public static TransactionSearch of(Collection<Transaction> transactions, TransactionFilter filter,
			Collection<Account> accounts, Map<Long, SearchLabels> labels) {
		Map<Long, Account> byId = accounts.stream().collect(Collectors.toMap(Account::id, Function.identity()));
		String query = filter.query() == null ? null : normalize(filter.query());
		List<Transaction> found = new ArrayList<>();
		BigDecimal spent = Money.ZERO;
		for (Transaction tx : transactions) {
			if (matches(tx, filter, query, byId, labels.get(tx.id()))) {
				found.add(tx);
				spent = spent.add(Spending.of(tx));
			}
		}
		return new TransactionSearch(found, spent);
	}

	private static boolean matches(Transaction tx, TransactionFilter filter, String query, Map<Long, Account> accounts,
			SearchLabels labels) {
		if (filter.extraordinary() != null && tx.extraordinary() != filter.extraordinary()) {
			return false;
		}
		if (filter.pending() != null && tx.isPending() != filter.pending()) {
			return false;
		}
		if (filter.provisional() && !tx.isProvisional()) {
			return false;
		}
		if (filter.nature() != null
				&& tx.natures().stream().map(NaturePart::nature).noneMatch(nature -> nature == filter.nature())) {
			return false;
		}
		if (filter.categoryId() != null && tx.counters()
			.stream()
			.filter(counter -> counter.status() != EntryStatus.REMOVED)
			.noneMatch(counter -> inCategory(accounts.get(counter.account().id()), filter.categoryId()))) {
			return false;
		}
		if (filter.payeeId() != null && (labels == null || !filter.payeeId().equals(labels.payeeId()))) {
			return false;
		}
		return query == null || textOf(tx, labels).contains(query);
	}

	private static boolean inCategory(Account account, long categoryId) {
		return account != null && (account.id() == categoryId
				|| (account.parentId() != null && account.parentId() == categoryId));
	}

	/** Tudo onde a busca procura, normalizado e separado por "|". */
	private static String textOf(Transaction tx, SearchLabels labels) {
		List<String> parts = new ArrayList<>();
		if (labels != null) {
			parts.add(labels.name());
			parts.add(labels.payeeName());
		}
		parts.add(tx.title());
		parts.add(tx.note());
		for (Entry fact : tx.facts()) {
			parts.add(fact.description());
			if (fact.counterparty() != null) {
				parts.add(fact.counterparty().name());
			}
			parts.addAll(amountWritings(fact.amount().abs()));
		}
		return parts.stream().filter(part -> part != null).map(TransactionSearch::normalize).collect(Collectors.joining("|"));
	}

	/** O valor como se escreve: {@code 4100.00}, {@code 4100,00} e {@code 4.100,00}. */
	private static List<String> amountWritings(BigDecimal amount) {
		String plain = Money.of(amount).toPlainString();
		String integer = plain.substring(0, plain.indexOf('.'));
		String cents = plain.substring(plain.indexOf('.') + 1);
		StringBuilder grouped = new StringBuilder();
		for (int i = 0; i < integer.length(); i++) {
			if (i > 0 && (integer.length() - i) % 3 == 0) {
				grouped.append('.');
			}
			grouped.append(integer.charAt(i));
		}
		return List.of(plain, integer + "," + cents, grouped + "," + cents);
	}

	/** Sem caixa, sem acento e com os espaços colapsados. */
	static String normalize(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("\\s+", " ")
			.strip();
	}
}
