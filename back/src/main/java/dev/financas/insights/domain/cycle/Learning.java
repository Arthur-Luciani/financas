package dev.financas.insights.domain.cycle;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.insights.domain.cycle.Learned.Kind;

/**
 * O que o Cofre aprendeu na semana (ADR-0027, capítulo 4), lido dos lotes de decisão do histórico: as
 * regras criadas ou editadas, os favorecidos que ganharam categoria padrão e os nomes juntados. Conta só o
 * que ainda vale: o lote desfeito sai, e a regra apagada ou desligada, o favorecido sem a categoria padrão
 * e o que foi juntado e não existe mais também.
 */
public final class Learning {

	/** A semana: os últimos 7 dias. */
	public static final Duration WINDOW = Duration.ofDays(7);

	/**
	 * As decisões da pessoa e o desfazer (que só conta quando refaz uma delas); a migração e a fonte não
	 * ensinam nada novo.
	 */
	public static final Set<ChangeCause> CAUSES = Set.of(ChangeCause.REVIEW, ChangeCause.RULES, ChangeCause.PAYEES,
			ChangeCause.TRANSACTION, ChangeCause.UNDO);

	private Learning() {
	}

	/**
	 * O aprendido, do mais novo para o mais velho.
	 *
	 * @param batches os lotes (os de fora da semana e das outras causas são ignorados)
	 * @param rules   as regras de agora
	 * @param payees  os favorecidos de agora
	 */
	public static List<Learned> of(Collection<ChangeBatch> batches, Instant now, Collection<Rule> rules,
			Collection<Payee> payees) {
		Instant from = now.minus(WINDOW);
		Map<Long, ChangeBatch> byId = batches.stream()
			.collect(Collectors.toMap(ChangeBatch::id, Function.identity(), (a, b) -> a));
		List<ChangeBatch> week = batches.stream()
			.filter(batch -> CAUSES.contains(batch.cause()) && batch.undoneBy() == null && batch.at().isAfter(from)
					&& (batch.cause() != ChangeCause.UNDO || isRedo(batch, byId)))
			.sorted(Comparator.comparing(ChangeBatch::at).thenComparingLong(ChangeBatch::id))
			.toList();
		Map<String, Learned> learned = new LinkedHashMap<>();
		for (ChangeBatch batch : week) {
			Set<Long> joinedAway = batch.changes()
				.stream()
				.filter(change -> change.before() instanceof Payee && change.after() == null)
				.map(change -> ((Payee) change.before()).id())
				.collect(Collectors.toSet());
			for (AggregateChange change : batch.changes()) {
				if (change.after() instanceof Rule after) {
					rule(learned, batch.at(), change.before() instanceof Rule before ? before : null, after, joinedAway);
				}
				else if (change.after() instanceof Payee after) {
					defaultCategory(learned, batch.at(), change.before() instanceof Payee before ? before : null,
							after);
				}
				else if (change.before() instanceof Payee gone) {
					joined(learned, batch, gone);
				}
			}
		}
		Map<Long, Rule> currentRules = rules.stream().collect(Collectors.toMap(Rule::id, Function.identity()));
		Map<Long, Payee> currentPayees = payees.stream().collect(Collectors.toMap(Payee::id, Function.identity()));
		List<Learned> stillValid = new ArrayList<>();
		for (Learned item : learned.values()) {
			boolean valid = switch (item.kind()) {
				case RULE_NEW, RULE_EDITED -> currentRules.containsKey(item.id()) && currentRules.get(item.id()).enabled();
				case DEFAULT_CATEGORY -> currentPayees.containsKey(item.id())
						&& currentPayees.get(item.id()).defaultAccountId() != null;
				case JOINED -> currentPayees.containsKey(item.id());
			};
			if (valid) {
				stillValid.add(item);
			}
		}
		return stillValid.reversed().stream().sorted(Comparator.comparing(Learned::at).reversed()).toList();
	}

	/**
	 * A regra nova, ou a que mudou o que diz. Só mudar de lugar na lista não conta, nem trocar o favorecido
	 * que foi juntado em outro no mesmo lote (juntar aponta as regras dele para o que fica).
	 */
	private static void rule(Map<String, Learned> learned, Instant at, Rule before, Rule after, Set<Long> joinedAway) {
		String key = "rule:" + after.id();
		if (before == null) {
			learned.remove(key);
			learned.put(key, new Learned(Kind.RULE_NEW, at, after.id(), null));
			return;
		}
		Rule.Conditions when = joinedAway.contains(before.when().payeeId())
				? before.when().withPayee(after.when().payeeId()) : before.when();
		if (when.equals(after.when()) && before.then().equals(after.then()) && (before.enabled() || !after.enabled())) {
			return;
		}
		Learned earlier = learned.remove(key);
		Kind kind = earlier != null && earlier.kind() == Kind.RULE_NEW ? Kind.RULE_NEW : Kind.RULE_EDITED;
		learned.put(key, new Learned(kind, at, after.id(), null));
	}

	/** O desfazer de um desfazer: refaz a decisão, e o que ela ensinou volta a contar. */
	private static boolean isRedo(ChangeBatch batch, Map<Long, ChangeBatch> byId) {
		ChangeBatch undone = batch.undoes() == null ? null : byId.get(batch.undoes());
		return undone != null && undone.cause() == ChangeCause.UNDO;
	}

	/** O favorecido que passou a ter categoria padrão, ou trocou a que tinha. */
	private static void defaultCategory(Map<String, Learned> learned, Instant at, Payee before, Payee after) {
		if (after.self() || after.defaultAccountId() == null
				|| before != null && Objects.equals(before.defaultAccountId(), after.defaultAccountId())) {
			return;
		}
		String key = "default:" + after.id();
		learned.remove(key);
		learned.put(key, new Learned(Kind.DEFAULT_CATEGORY, at, after.id(), null));
	}

	/** O favorecido apagado cujos nomes foram para outro, no mesmo lote: juntar. */
	private static void joined(Map<String, Learned> learned, ChangeBatch batch, Payee gone) {
		for (AggregateChange change : batch.changes()) {
			if (change.after() instanceof Payee kept && !kept.id().equals(gone.id())
					&& kept.identifiers().containsAll(gone.identifiers())
					&& !(change.before() instanceof Payee before && before.identifiers().containsAll(gone.identifiers()))) {
				String key = "joined:" + kept.id() + ":" + gone.id();
				learned.remove(key);
				learned.put(key, new Learned(Kind.JOINED, batch.at(), kept.id(), gone.label()));
				return;
			}
		}
	}
}
