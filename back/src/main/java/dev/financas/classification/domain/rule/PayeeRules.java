package dev.financas.classification.domain.rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.financas.classification.domain.payee.Payee;

/**
 * As regras que a categoria padrão e o "sou eu" de um favorecido viram (ADR-0036, itens 2, 3 e 7). A regra do
 * favorecido é reconhecida pela forma, sem marca: só o favorecido (e a direção, no "sou eu") como condição e só
 * uma conta como ação.
 *
 * <ul>
 * <li>{@link Kind#DEFAULT}: "favorecido é X → conta Y" (uma condição, a mais baixa por especificidade);</li>
 * <li>{@link Kind#SELF_OUT}: "favorecido é X, saída → conta Y", com "Contas próprias não acompanhadas" quando
 * ele não tem conta;</li>
 * <li>{@link Kind#SELF_IN}: "favorecido é X, entrada → conta Y" (transferência dos dois lados).</li>
 * </ul>
 *
 * As regras novas entram abaixo das que já existem, para o desempate manual repetir o "sempre abaixo das
 * regras" de antes.
 */
public final class PayeeRules {

	/** Qual das regras do favorecido. */
	public enum Kind {

		DEFAULT(null), SELF_OUT(Direction.OUT), SELF_IN(Direction.IN);

		private final Direction direction;

		Kind(Direction direction) {
			this.direction = direction;
		}

		public Direction direction() {
			return direction;
		}
	}

	/**
	 * O que gravar e apagar para as regras acompanharem uma mudança no favorecido.
	 *
	 * @param save   as regras a gravar: as editadas (com id) e as novas (sem id, com a prioridade já posta)
	 * @param delete os ids das regras a apagar
	 */
	public record Plan(List<Rule> save, List<Long> delete) {
	}

	private PayeeRules() {
	}

	/** A conta de cada regra que o favorecido pede: "sou eu" no lugar da categoria padrão. */
	public static Map<Kind, Long> wanted(Payee payee, long ownUntrackedId) {
		Map<Kind, Long> wanted = new EnumMap<>(Kind.class);
		if (payee.self()) {
			long account = payee.defaultAccountId() == null ? ownUntrackedId : payee.defaultAccountId();
			wanted.put(Kind.SELF_OUT, account);
			wanted.put(Kind.SELF_IN, account);
		}
		else if (payee.defaultAccountId() != null) {
			wanted.put(Kind.DEFAULT, payee.defaultAccountId());
		}
		return wanted;
	}

	/** A regra nova (sem id, ligada) do favorecido. */
	public static Rule rule(long payeeId, Kind kind, long accountId) {
		return Rule.of(Rule.Conditions.builder().payee(payeeId).direction(kind.direction()).build(),
				new Rule.Actions(null, accountId, false));
	}

	/** Qual regra do favorecido {@code payeeId} é esta, pela forma; vazio se não é regra dele. */
	public static Optional<Kind> kindOf(Rule rule, long payeeId) {
		Rule.Conditions when = rule.when();
		Rule.Actions then = rule.then();
		if (!Objects.equals(when.payeeId(), payeeId) || then.title() != null || then.extraordinary()
				|| then.counterAccountId() == null || when.specificity() != (when.direction() == null ? 1 : 2)) {
			return Optional.empty();
		}
		for (Kind kind : Kind.values()) {
			if (kind.direction() == when.direction()) {
				return Optional.of(kind);
			}
		}
		return Optional.empty();
	}

	/** As regras do favorecido entre {@code rules}, na ordem em que vieram. */
	public static List<Rule> of(Collection<Rule> rules, long payeeId) {
		return rules.stream().filter(rule -> kindOf(rule, payeeId).isPresent()).toList();
	}

	/** O favorecido é "sou eu": tem a regra da saída ou a da entrada. */
	public static boolean isSelf(Collection<Rule> rules, long payeeId) {
		return of(rules, payeeId).stream().anyMatch(rule -> kindOf(rule, payeeId).orElseThrow() != Kind.DEFAULT);
	}

	/** A conta da categoria padrão do favorecido, se a regra dela existe. */
	public static Optional<Long> defaultAccount(Collection<Rule> rules, long payeeId) {
		return of(rules, payeeId).stream()
			.filter(rule -> kindOf(rule, payeeId).orElseThrow() == Kind.DEFAULT)
			.map(rule -> rule.then().counterAccountId())
			.findFirst();
	}

	/**
	 * O que mudar nas regras quando o favorecido passa de {@code before} (nulo = não existia) para
	 * {@code after}: só as regras cuja conta pedida mudou. Uma regra do mesmo formato que a pessoa fez à mão
	 * não é tocada se o favorecido nunca pediu aquela regra.
	 */
	public static Plan sync(Payee before, Payee after, Collection<Rule> rules, long ownUntrackedId) {
		Map<Kind, Long> wasWanted = before == null ? Map.of() : wanted(before, ownUntrackedId);
		Map<Kind, Long> isWanted = wanted(after, ownUntrackedId);
		List<Rule> mine = of(rules, after.id());
		int next = rules.stream().mapToInt(Rule::priority).max().orElse(0) + 1;
		List<Rule> save = new ArrayList<>();
		List<Long> delete = new ArrayList<>();
		for (Kind kind : Kind.values()) {
			Long was = wasWanted.get(kind);
			Long is = isWanted.get(kind);
			if (Objects.equals(was, is)) {
				continue;
			}
			Optional<Rule> existing = mine.stream()
				.filter(rule -> kindOf(rule, after.id()).orElseThrow() == kind)
				.findFirst();
			if (is == null) {
				existing.ifPresent(rule -> delete.add(rule.id()));
			}
			else if (existing.isPresent()) {
				save.add(existing.get().withActions(new Rule.Actions(null, is, false)));
			}
			else {
				save.add(rule(after.id(), kind, is).withPriority(next++));
			}
		}
		return new Plan(List.copyOf(save), List.copyOf(delete));
	}
}
