package dev.financas.boot.domain.migration;

import java.util.List;

/** O que a migração lê do banco do app antigo (v0). */
public record V0Data(List<V0Category> categories, List<V0Payee> payees, List<V0Rule> rules,
		List<String> ignoredRecurring, List<V0Transaction> transactions) {

	public V0Data {
		categories = List.copyOf(categories);
		payees = List.copyOf(payees);
		rules = List.copyOf(rules);
		ignoredRecurring = List.copyOf(ignoredRecurring);
		transactions = List.copyOf(transactions);
	}
}
