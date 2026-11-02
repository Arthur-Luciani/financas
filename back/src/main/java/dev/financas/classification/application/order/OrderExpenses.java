package dev.financas.classification.application.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Quais transações a busca de pedidos procura: o gasto (alguma parte é {@link Nature#EXPENSE}) com um só lançamento de
 * fato, confirmado, numa conta acompanhada. O valor buscado é o do lançamento.
 */
final class OrderExpenses {

	private OrderExpenses() {
	}

	record Expense(long id, LocalDate date, BigDecimal value, String name) {
	}

	static Optional<Expense> of(Transaction transaction) {
		if (transaction.id() == null
				|| transaction.natures().stream().noneMatch(part -> part.nature() == Nature.EXPENSE)) {
			return Optional.empty();
		}
		List<Entry> facts = transaction.facts().stream().filter(fact -> fact.status() != EntryStatus.REMOVED).toList();
		if (facts.size() != 1 || facts.getFirst().status() != EntryStatus.POSTED) {
			return Optional.empty();
		}
		Entry fact = facts.getFirst();
		String name = transaction.title() != null ? transaction.title()
				: fact.description() != null ? fact.description() : "";
		return Optional.of(new Expense(transaction.id(), transaction.date(), fact.amount().abs(), name));
	}
}
