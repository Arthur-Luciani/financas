package dev.financas.classification.domain.rule;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.financas.ledger.domain.transaction.Entry;

/**
 * A regra do favorecido (ADR-0036, itens 2, 3 e 7): "favorecido é X → conta Y", com ou sem a direção. É
 * reconhecida pela forma, sem marca: só o favorecido (e a direção) como condição e só uma conta como ação.
 * Uma regra feita à mão com essa forma é tratada como ela.
 *
 * <p>
 * Não há "sou eu": a regra para uma conta sua já é uma transferência, pela classe da conta (ADR-0014). A regra
 * nova entra abaixo das que já existem, para o desempate manual repetir o "sempre abaixo das regras" de antes.
 */
public final class PayeeRules {

	private PayeeRules() {
	}

	/** A regra nova (sem id, ligada) do favorecido; sem direção, vale para as duas. */
	public static Rule rule(long payeeId, Direction direction, long accountId) {
		return Rule.of(Rule.Conditions.builder().payee(payeeId).direction(direction).build(),
				new Rule.Actions(null, accountId, false));
	}

	/** Esta regra é a regra do favorecido {@code payeeId}, pela forma? */
	public static boolean isOf(Rule rule, long payeeId) {
		Rule.Conditions when = rule.when();
		Rule.Actions then = rule.then();
		return Objects.equals(when.payeeId(), payeeId) && then.title() == null && !then.extraordinary()
				&& then.counterAccountId() != null && when.specificity() == (when.direction() == null ? 1 : 2);
	}

	/** As regras do favorecido entre {@code rules}, em ordem efetiva. */
	public static List<Rule> of(Collection<Rule> rules, long payeeId) {
		return RuleOrder.sorted(rules).stream().filter(rule -> isOf(rule, payeeId)).toList();
	}

	/**
	 * A regra do favorecido que decide o fato: entre as dele que casam (a de direção só na direção dela), a
	 * primeira na ordem efetiva.
	 */
	public static Optional<Rule> deciding(Collection<Rule> rules, long payeeId, Entry fact) {
		return of(rules, payeeId).stream().filter(rule -> rule.matches(fact, payeeId)).findFirst();
	}

	/**
	 * A conta mostrada do favorecido: a da regra sem direção; sem ela, a conta comum das regras de saída e de
	 * entrada, quando as duas existem e apontam para a mesma conta; senão, nenhuma.
	 */
	public static Optional<Long> shownAccount(Collection<Rule> rules, long payeeId) {
		List<Rule> mine = of(rules, payeeId);
		Optional<Long> any = mine.stream()
			.filter(rule -> rule.when().direction() == null)
			.map(rule -> rule.then().counterAccountId())
			.findFirst();
		if (any.isPresent()) {
			return any;
		}
		Optional<Long> out = accountOf(mine, Direction.OUT);
		Optional<Long> in = accountOf(mine, Direction.IN);
		return out.isPresent() && out.equals(in) ? out : Optional.empty();
	}

	/** Quando a última regra do favorecido mudou; vazio se nenhuma tem data. */
	public static Optional<Instant> lastChange(Collection<Rule> rules, long payeeId) {
		return of(rules, payeeId).stream()
			.filter(rule -> rule.stamp() != null)
			.map(rule -> rule.stamp().updatedAt())
			.max(Comparator.naturalOrder());
	}

	private static Optional<Long> accountOf(List<Rule> mine, Direction direction) {
		return mine.stream()
			.filter(rule -> rule.when().direction() == direction)
			.map(rule -> rule.then().counterAccountId())
			.findFirst();
	}
}
