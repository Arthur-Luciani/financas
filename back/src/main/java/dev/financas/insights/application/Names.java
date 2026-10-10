package dev.financas.insights.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.ledger.domain.transaction.Transaction;

/** O que a classificação resolveu para as transações (a resolução gravada, ADR-0017): as leituras só leem. */
@Component
public class Names {

	private final Reclassifier reclassifier;

	public Names(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	/** A resolução de cada transação, pelo id. */
	public Map<Long, Resolution> resolutions(Collection<Transaction> transactions) {
		return reclassifier.resolutionsOf(transactions);
	}

	/** O nome mostrado de cada transação, pelo id (só as que têm nome). */
	public Map<Long, String> of(Collection<Transaction> transactions) {
		return of(resolutions(transactions));
	}

	/** O nome mostrado de cada transação, das resoluções já lidas. */
	public static Map<Long, String> of(Map<Long, Resolution> resolutions) {
		Map<Long, String> names = new HashMap<>();
		resolutions.forEach((id, resolution) -> {
			if (resolution.name() != null) {
				names.put(id, resolution.name());
			}
		});
		return names;
	}
}
