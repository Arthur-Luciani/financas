package dev.financas.classification.application.rule;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;

/**
 * O repositório de regras que os casos de uso recebem: grava pelo de verdade e anota no histórico o
 * antes e o depois (ADR-0016), relidos do banco. O desfazer restaura também a posição. Carimba a regra
 * (ADR-0033, item 3): criada agora, ou mudada agora se o que ela decide mudou (a posição não conta).
 */
@Primary
@Component
public class RecordingRuleRepository implements RuleRepository {

	private final RuleRepository delegate;

	private final ChangeRecorder recorder;

	private final Clock clock;

	public RecordingRuleRepository(@Qualifier("jdbcRuleRepository") RuleRepository delegate, ChangeRecorder recorder,
			Clock clock) {
		this.delegate = delegate;
		this.recorder = recorder;
		this.clock = clock;
	}

	@Override
	public Rule save(Rule rule) {
		Rule before = rule.id() == null ? null : before(rule.id());
		Rule saved = delegate.save(stamped(rule, before));
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public void delete(long id) {
		Rule before = before(id);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public List<Rule> findEffective(Boolean enabled, int limit, int offset) {
		return delegate.findEffective(enabled, limit, offset);
	}

	@Override
	public Totals totals(Instant since) {
		return delegate.totals(since);
	}

	@Override
	public Map<Long, Integer> positionsOf(Collection<Long> ids) {
		return delegate.positionsOf(ids);
	}

	@Override
	public Optional<Rule> neighbor(Rule rule, int delta, Scope scope) {
		return delegate.neighbor(rule, delta, scope);
	}

	@Override
	public List<Rule> findByPayees(Collection<Long> payeeIds) {
		return delegate.findByPayees(payeeIds);
	}

	@Override
	public List<Rule> findGeneral(int limit) {
		return delegate.findGeneral(limit);
	}

	@Override
	public int countGeneral() {
		return delegate.countGeneral();
	}

	@Override
	public List<Rule> findAll() {
		return delegate.findAll();
	}

	@Override
	public List<Rule> findByIds(Collection<Long> ids) {
		return delegate.findByIds(ids);
	}

	@Override
	public List<Rule> findByPayee(long payeeId) {
		return delegate.findByPayee(payeeId);
	}

	@Override
	public boolean existsWithPayee(long payeeId) {
		return delegate.existsWithPayee(payeeId);
	}

	@Override
	public List<Rule> findByPriorityBetween(int from, int to) {
		return delegate.findByPriorityBetween(from, to);
	}

	@Override
	public OptionalInt maxPriority() {
		return delegate.maxPriority();
	}

	@Override
	public OptionalInt minPriority() {
		return delegate.minPriority();
	}

	@Override
	public int count() {
		return delegate.count();
	}

	@Override
	public Optional<Rule> findById(long id) {
		return delegate.findById(id);
	}

	private Rule stamped(Rule rule, Rule before) {
		if (before == null) {
			return rule.withStamp(Stamp.createdAt(clock.instant()));
		}
		return rule.withStamp(before.decidesTheSameAs(rule) ? before.stamp() : Stamp.changed(before.stamp(), clock.instant()));
	}

	/**
	 * O antes: o último depois que a alteração aberta já tem, ou, se ele ainda não mudou nela, o que está no banco (o
	 * primeiro antes sempre vem do banco, ADR-0016; #565).
	 */
	private Rule before(long id) {
		Optional<AggregateChange> open = recorder.openChange(key(id));
		return open.isPresent() ? (Rule) open.get().after() : delegate.findById(id).orElse(null);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(ClassificationAggregates.RULE, id);
	}
}
