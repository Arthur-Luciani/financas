package dev.financas.application.statement;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;

import dev.financas.domain.statement.StatementLine;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Transaction;

/**
 * Casa as linhas relidas de um extrato com as transacoes que ja existem (reprocessar,
 * ADR-0010). Mesmo numero de linhas: pela posicao. Numero diferente: por data + valor +
 * favorecido, na ordem; depois por data + valor; o que sobra da releitura e linha nova, o
 * que sobra do banco e linha que saiu.
 */
final class StatementMatcher {

	private StatementMatcher() {
	}

	/** Uma transacao existente e a linha relida que ficou com ela ({@code index} = nova posicao). */
	record Kept(Transaction transaction, int index, StatementLine line) {

		boolean changed() {
			return transaction.sequence() != index || !transaction.hasFactsOf(line);
		}
	}

	/** @param added posicoes das linhas novas na releitura */
	record Plan(List<Kept> kept, List<Integer> added, List<Transaction> removed) {
	}

	static Plan match(List<Transaction> existing, List<StatementLine> lines) {
		if (existing.size() == lines.size()) {
			List<Kept> kept = new ArrayList<>();
			for (int i = 0; i < lines.size(); i++) {
				kept.add(new Kept(existing.get(i), i, lines.get(i)));
			}
			return new Plan(kept, List.of(), List.of());
		}

		Transaction[] owner = new Transaction[lines.size()];
		Set<Long> used = new HashSet<>();
		pass(existing, lines, owner, used, (t, l) -> sameDayAndAmount(t, l)
				&& Objects.equals(t.counterpartyKey(), Counterparty.key(l.counterparty())));
		pass(existing, lines, owner, used, StatementMatcher::sameDayAndAmount);

		List<Kept> kept = new ArrayList<>();
		List<Integer> added = new ArrayList<>();
		for (int i = 0; i < lines.size(); i++) {
			if (owner[i] != null) {
				kept.add(new Kept(owner[i], i, lines.get(i)));
			}
			else {
				added.add(i);
			}
		}
		List<Transaction> removed = existing.stream().filter(t -> !used.contains(t.id())).toList();
		return new Plan(kept, added, removed);
	}

	private static void pass(List<Transaction> existing, List<StatementLine> lines, Transaction[] owner, Set<Long> used,
			BiPredicate<Transaction, StatementLine> same) {
		for (int i = 0; i < lines.size(); i++) {
			if (owner[i] != null) {
				continue;
			}
			for (Transaction t : existing) {
				if (!used.contains(t.id()) && same.test(t, lines.get(i))) {
					owner[i] = t;
					used.add(t.id());
					break;
				}
			}
		}
	}

	private static boolean sameDayAndAmount(Transaction t, StatementLine l) {
		return t.date().equals(l.postingDate()) && t.amount().compareTo(l.amount()) == 0;
	}
}
