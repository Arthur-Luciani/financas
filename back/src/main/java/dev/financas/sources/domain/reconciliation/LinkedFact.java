package dev.financas.sources.domain.reconciliation;

import java.util.Objects;
import java.util.Set;

import dev.financas.ledger.domain.transaction.Entry;

/**
 * Um lançamento de fato do Livro vinculado a registros de origem de uma conexão: o que a
 * conciliação já conhece.
 *
 * @param externalIds os ids da fonte que já apontaram para este lançamento (o pendente e o
 *                    efetivado podem ter ids diferentes)
 * @param providerIds os ids da instituição que já vieram com ele
 * @param joined      a transação dele tem outros fatos (foi juntada)
 */
public record LinkedFact(Entry entry, Set<String> externalIds, Set<String> providerIds, boolean joined) {

	public LinkedFact {
		Objects.requireNonNull(entry, "entry must not be null");
		if (entry.id() == null || !entry.isFact()) {
			throw new IllegalArgumentException("O vínculo é com um lançamento de fato gravado");
		}
		externalIds = Set.copyOf(externalIds);
		providerIds = Set.copyOf(providerIds);
	}

	public long entryId() {
		return entry.id();
	}
}
