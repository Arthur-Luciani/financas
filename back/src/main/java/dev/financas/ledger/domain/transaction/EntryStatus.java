package dev.financas.ledger.domain.transaction;

import java.util.Collection;

/** Status do lançamento (ADR-0014, item 10). */
public enum EntryStatus {

	/** Ainda não efetivado na fonte: conta no saldo com pendentes, não no efetivado. */
	PENDING,
	POSTED,
	/** Sumiu da fonte: não conta em saldo nem em análise, mas não é apagado (pode reaparecer). */
	REMOVED;

	/**
	 * O status das contrapartidas, que acompanham os fatos: removidas se todos os fatos foram
	 * removidos; pendentes se algum fato está pendente; senão efetivadas.
	 */
	public static EntryStatus ofCounters(Collection<EntryStatus> factStatuses) {
		if (!factStatuses.isEmpty() && factStatuses.stream().allMatch(status -> status == REMOVED)) {
			return REMOVED;
		}
		return factStatuses.contains(PENDING) ? PENDING : POSTED;
	}
}
