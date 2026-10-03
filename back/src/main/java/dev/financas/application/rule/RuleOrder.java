package dev.financas.application.rule;

import java.util.ArrayList;
import java.util.List;

import dev.financas.domain.rule.Rule;

/**
 * Mexer na ordem das regras (ADR-0012, item 3): a lista e renumerada de 1 em diante e so as
 * que mudaram de prioridade sao gravadas (cada gravacao vira uma linha no historico).
 */
final class RuleOrder {

	private RuleOrder() {
	}

	/** Poe {@code moved} logo acima de {@code aboveId} e renumera. */
	static void placeAbove(RuleRepository repository, Rule moved, long aboveId) {
		List<Rule> all = new ArrayList<>(repository.findAll());
		all.removeIf(r -> r.id().equals(moved.id()));
		int at = 0;
		while (at < all.size() && !all.get(at).id().equals(aboveId)) {
			at++;
		}
		if (at == all.size()) {
			throw new IllegalArgumentException("Regra " + aboveId + " não existe");
		}
		all.add(at, moved);
		save(repository, all);
	}

	/** Grava a lista nesta ordem (prioridade 1, 2, 3...), so o que mudou. */
	static void save(RuleRepository repository, List<Rule> ordered) {
		for (int i = 0; i < ordered.size(); i++) {
			Rule rule = ordered.get(i);
			if (rule.priority() != i + 1) {
				repository.save(rule.withPriority(i + 1));
			}
		}
	}
}
