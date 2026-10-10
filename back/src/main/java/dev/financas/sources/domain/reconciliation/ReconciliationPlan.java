package dev.financas.sources.domain.reconciliation;

import java.util.List;

import dev.financas.sources.domain.reconciliation.Outcome.Removed;
import dev.financas.sources.domain.reconciliation.Outcome.Unchanged;

/** O que a conciliação decidiu numa conta: uma decisão por transação da fonte e por remoção. */
public record ReconciliationPlan(List<Outcome> outcomes) {

	public ReconciliationPlan {
		outcomes = List.copyOf(outcomes);
	}

	/** Algum lançamento nasce, muda ou é removido? */
	public boolean changesTheLedger() {
		return outcomes.stream().anyMatch(outcome -> !(outcome instanceof Unchanged));
	}

	/** Os lançamentos removidos de transações juntadas: o dinheiro "some" entre as contas. */
	public List<Long> removedFromJoined() {
		return outcomes.stream()
			.filter(outcome -> outcome instanceof Removed removed && removed.joined())
			.map(outcome -> ((Removed) outcome).entryId())
			.toList();
	}
}
