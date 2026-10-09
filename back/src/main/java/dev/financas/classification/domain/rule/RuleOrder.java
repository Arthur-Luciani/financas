package dev.financas.classification.domain.rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A ordem das regras (ADR-0012, item 3): uma lista global, a primeira que casa vence. Regra nova
 * entra no topo; editar mantém o lugar. Cada operação devolve a lista inteira, renumerada de 1 em
 * diante; quem grava grava só as que mudaram ({@link #changed}), e cada uma vira uma mudança no
 * histórico.
 */
public final class RuleOrder {

	private static final Comparator<Rule> ORDER = Comparator.comparingInt(Rule::priority)
		.thenComparing(Rule::id, Comparator.nullsLast(Comparator.naturalOrder()));

	private RuleOrder() {
	}

	/** Em ordem de prioridade (empate pelo id). */
	public static List<Rule> sorted(Collection<Rule> rules) {
		return rules.stream().sorted(ORDER).toList();
	}

	/** {@code created} no topo, as outras abaixo na ordem em que estavam. */
	public static List<Rule> onTop(Collection<Rule> rules, Rule created) {
		List<Rule> all = new ArrayList<>(sorted(rules));
		all.removeIf(rule -> rule.id() != null && rule.id().equals(created.id()));
		all.addFirst(created);
		return renumbered(all);
	}

	/** {@code moved} logo acima da regra {@code aboveId}. */
	public static List<Rule> above(Collection<Rule> rules, Rule moved, long aboveId) {
		List<Rule> all = new ArrayList<>(sorted(rules));
		all.removeIf(rule -> Objects.equals(rule.id(), moved.id()));
		int at = 0;
		while (at < all.size() && !Objects.equals(all.get(at).id(), aboveId)) {
			at++;
		}
		if (at == all.size()) {
			throw new IllegalArgumentException("A regra " + aboveId + " não existe");
		}
		all.add(at, moved);
		return renumbered(all);
	}

	/** As regras na ordem dos ids, que precisa ter todas, uma vez cada. */
	public static List<Rule> reorder(Collection<Rule> rules, List<Long> ids) {
		Map<Long, Rule> byId = rules.stream().collect(Collectors.toMap(Rule::id, Function.identity()));
		if (ids.size() != rules.size() || !new HashSet<>(ids).equals(byId.keySet())) {
			throw new IllegalArgumentException("A nova ordem precisa ter todas as regras, uma vez cada");
		}
		return renumbered(ids.stream().map(byId::get).toList());
	}

	/** As regras de {@code after} cuja prioridade não é mais a de {@code before} (ou que são novas). */
	public static List<Rule> changed(Collection<Rule> before, List<Rule> after) {
		Map<Long, Integer> priorities = before.stream()
			.filter(rule -> rule.id() != null)
			.collect(Collectors.toMap(Rule::id, Rule::priority));
		return after.stream()
			.filter(rule -> rule.id() == null || !Objects.equals(priorities.get(rule.id()), rule.priority()))
			.toList();
	}

	private static List<Rule> renumbered(List<Rule> ordered) {
		List<Rule> result = new ArrayList<>();
		for (int i = 0; i < ordered.size(); i++) {
			result.add(ordered.get(i).withPriority(i + 1));
		}
		return result;
	}
}
