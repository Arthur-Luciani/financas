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
 * A ordem das regras (ADR-0012, item 3, e ADR-0036, item 1): a primeira que casa vence. A ordem efetiva
 * ({@link #sorted}) é por especificidade, a de mais condições primeiro; a ordem manual, a lista global
 * pela {@code priority}, desempata entre as de mesma especificidade. Regra nova entra no topo da manual
 * (vale primeiro só dentro da mesma especificidade); editar mantém o lugar. Cada operação manual devolve a
 * lista inteira, renumerada de 1 em diante, sem perder a ordem manual entre especificidades; quem grava
 * grava só as que mudaram ({@link #changed}), e cada uma vira uma mudança no histórico.
 */
public final class RuleOrder {

	private static final Comparator<Rule> MANUAL = Comparator.comparingInt(Rule::priority)
		.thenComparing(Rule::id, Comparator.nullsLast(Comparator.naturalOrder()));

	private static final Comparator<Rule> EFFECTIVE = Comparator
		.comparingInt((Rule rule) -> rule.when().specificity())
		.reversed()
		.thenComparing(MANUAL);

	private RuleOrder() {
	}

	/** Em ordem efetiva: mais condições primeiro, depois a prioridade, depois o id. */
	public static List<Rule> sorted(Collection<Rule> rules) {
		return rules.stream().sorted(EFFECTIVE).toList();
	}

	/** {@code first} vale antes de {@code second} na ordem efetiva? */
	public static boolean precedes(Rule first, Rule second) {
		return EFFECTIVE.compare(first, second) < 0;
	}

	/** Em ordem manual (a prioridade, desempate pelo id), sem olhar a especificidade. */
	private static List<Rule> manual(Collection<Rule> rules) {
		return rules.stream().sorted(MANUAL).toList();
	}

	/** {@code created} no topo, as outras abaixo na ordem em que estavam. */
	public static List<Rule> onTop(Collection<Rule> rules, Rule created) {
		List<Rule> all = new ArrayList<>(manual(rules));
		all.removeIf(rule -> rule.id() != null && rule.id().equals(created.id()));
		all.addFirst(created);
		return renumbered(all);
	}

	/** {@code moved} logo acima da regra {@code aboveId}. */
	public static List<Rule> above(Collection<Rule> rules, Rule moved, long aboveId) {
		List<Rule> all = new ArrayList<>(manual(rules));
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
