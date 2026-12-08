package dev.financas.classification.infra.payee;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.history.application.TrackedAggregate;

/**
 * O favorecido no histórico (ADR-0016). O desfazer recria com o mesmo id e os mesmos
 * identificadores; o favorecido criado só sai se nenhuma regra o usa, e a conta padrão tem de existir.
 */
@Component
public class TrackedPayees implements TrackedAggregate<Payee> {

	private final JdbcPayeeRepository payees;

	private final JdbcRuleRepository rules;

	private final JsonMapper json;

	public TrackedPayees(JdbcPayeeRepository payees, JdbcRuleRepository rules, JsonMapper json) {
		this.payees = payees;
		this.rules = rules;
		this.json = json;
	}

	@Override
	public String type() {
		return ClassificationAggregates.PAYEE;
	}

	@Override
	public Map<Long, Payee> findByIds(Collection<Long> ids) {
		Map<Long, Payee> found = new HashMap<>();
		payees.findByIds(ids).forEach(payee -> found.put(payee.id(), payee));
		return found;
	}

	/** Os apagados e as regras que os usam lidos de uma vez (#565). */
	@Override
	public void restore(List<Payee> states, List<Long> removedIds) {
		Map<Long, Payee> removed = removedIds.isEmpty() ? Map.of() : findByIds(removedIds);
		Set<Long> inRules = new HashSet<>();
		if (!removedIds.isEmpty()) {
			rules.findByPayees(removedIds).forEach(rule -> inRules.add(rule.when().payeeId()));
		}
		for (long id : removedIds) {
			Payee payee = Optional.ofNullable(removed.get(id)).orElseThrow();
			if (inRules.contains(id)) {
				throw new IllegalStateException("\"" + payee.label() + "\" é condição de uma regra e não pode ser apagado");
			}
			payees.delete(id);
		}
		for (Payee state : states) {
			payees.releaseIdentifiersFor(state);
			payees.save(state);
		}
	}

	@Override
	public String toSnapshot(Payee state) {
		return json.writeValueAsString(PayeeSnapshot.of(state));
	}

	@Override
	public Payee fromSnapshot(String snapshot) {
		return json.readValue(snapshot, PayeeSnapshot.class).toDomain();
	}

	/** O favorecido como fica no histórico; as fotografias de antes das datas vêm sem elas. */
	record PayeeSnapshot(Long id, String nickname, List<IdentifierSnapshot> identifiers, Instant createdAt,
			Instant updatedAt) {

		static PayeeSnapshot of(Payee p) {
			Stamp stamp = p.stamp();
			return new PayeeSnapshot(p.id(), p.nickname(),
					p.identifiers().stream().map(i -> new IdentifierSnapshot(i.kind(), i.value())).toList(),
					stamp == null ? null : stamp.createdAt(), stamp == null ? null : stamp.updatedAt());
		}

		Payee toDomain() {
			return new Payee(id, new TreeSet<>(
					identifiers.stream().map(i -> new PayeeIdentifier(i.kind(), i.value())).toList()), nickname,
					updatedAt == null ? null : new Stamp(createdAt, updatedAt));
		}
	}

	record IdentifierSnapshot(PayeeIdentifier.Kind kind, String value) {
	}
}
