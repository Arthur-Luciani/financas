package dev.financas.sources.domain.reconciliation;

import java.util.List;

import dev.financas.sources.domain.reconciliation.Outcome.Removed;

/** O que a conciliação decidiu numa conta: uma decisão por transação da fonte e por remoção. */
public record ReconciliationPlan(List<Outcome> outcomes) {

	public ReconciliationPlan {
		outcomes = List.copyOf(outcomes);
	}

	/** Os lançamentos removidos de transações juntadas: o dinheiro "some" entre as contas. */
	public List<Long> removedFromJoined() {
		return outcomes.stream()
			.filter(outcome -> outcome instanceof Removed removed && removed.joined())
			.map(outcome -> ((Removed) outcome).entryId())
			.toList();
	}
}
