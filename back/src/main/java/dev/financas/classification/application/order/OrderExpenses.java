package dev.financas.classification.application.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Quais transações a busca de pedidos procura: o gasto (alguma parte é {@link Nature#EXPENSE}) ou a saída ainda em "A
 * classificar" (a contrapartida em "A classificar" cresce no positivo, como a despesa), com um só lançamento de fato,
 * confirmado, numa conta acompanhada. O valor buscado é o do lançamento. A saída sem categoria entra porque é o caso
 * principal (ADR-0042): o descritor que não diz o que foi comprado é o que nenhuma regra classifica, e o nome do pedido
 * ajuda a classificar.
 */
final class OrderExpenses {

	private OrderExpenses() {
	}

	record Expense(long id, LocalDate date, BigDecimal value, String name) {
	}

	static Optional<Expense> of(Transaction transaction) {
		if (transaction.id() == null || !(isExpense(transaction) || isPendingOutflow(transaction))) {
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

	private static boolean isExpense(Transaction transaction) {
		return transaction.natures().stream().anyMatch(part -> part.nature() == Nature.EXPENSE);
	}

	/** O dinheiro saiu e a contrapartida ainda é "A classificar": a entrada pendente (receita, estorno) não conta. */
	private static boolean isPendingOutflow(Transaction transaction) {
		return transaction.counters()
			.stream()
			.anyMatch(counter -> counter.status() != EntryStatus.REMOVED
					&& counter.account().isSystem(SystemAccount.SUSPENSE) && counter.amount().signum() > 0);
	}
}
