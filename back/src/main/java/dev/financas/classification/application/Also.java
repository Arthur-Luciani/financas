package dev.financas.classification.application;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.rule.Rule;

/**
 * O que a operação cita além das transações que classifica (#558): favorecidos e contas por id (o rótulo de uma regra,
 * a conta escolhida, a lista de favorecidos) e regras por id (a de cima, na reordenação). O favorecido citado traz
 * todas as regras dele, como o achado pela contraparte.
 */
public record Also(Set<Long> payeeIds, Set<Long> accountIds, Set<Long> ruleIds) {

	/** Nada além das transações. */
	public static final Also NOTHING = new Also(Set.of(), Set.of(), Set.of());

	public Also {
		payeeIds = clean(payeeIds);
		accountIds = clean(accountIds);
		ruleIds = clean(ruleIds);
	}

	/** Os favorecidos e as contas que as regras citam (para o rótulo e a validação delas). */
	public static Also rules(Collection<Rule> rules) {
		return new Also(Candidates.payeeIds(rules), Candidates.accountIds(rules, List.of()), Set.of());
	}

	public static Also rules(Rule... rules) {
		return rules(Stream.of(rules).filter(Objects::nonNull).toList());
	}

	public static Also payees(Collection<Long> ids) {
		return new Also(ids.stream().filter(Objects::nonNull).collect(Collectors.toSet()), Set.of(), Set.of());
	}

	public static Also accounts(Long... ids) {
		return new Also(Set.of(), set(ids), Set.of());
	}

	public static Also ruleIds(Long... ids) {
		return new Also(Set.of(), Set.of(), set(ids));
	}

	/** Isto e aquilo. */
	public Also and(Also other) {
		return new Also(union(payeeIds, other.payeeIds), union(accountIds, other.accountIds),
				union(ruleIds, other.ruleIds));
	}

	private static Set<Long> set(Long... ids) {
		return Stream.of(ids).filter(Objects::nonNull).collect(Collectors.toSet());
	}

	private static Set<Long> union(Set<Long> a, Set<Long> b) {
		Set<Long> all = new LinkedHashSet<>(a);
		all.addAll(b);
		return all;
	}

	private static Set<Long> clean(Set<Long> ids) {
		return ids == null ? Set.of() : ids.stream().filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
	}
}
