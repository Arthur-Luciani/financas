package dev.financas.classification.application.rule;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateKey;

/**
 * O repositório de regras que os casos de uso recebem: grava pelo de verdade e anota no histórico o
 * antes e o depois (ADR-0016), relidos do banco. O desfazer restaura também a posição.
 */
@Primary
@Component
public class RecordingRuleRepository implements RuleRepository {

	private final RuleRepository delegate;

	private final ChangeRecorder recorder;

	public RecordingRuleRepository(@Qualifier("jdbcRuleRepository") RuleRepository delegate, ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Rule save(Rule rule) {
		Rule before = rule.id() == null ? null : delegate.findById(rule.id()).orElse(null);
		Rule saved = delegate.save(rule);
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public void delete(long id) {
		Rule before = delegate.findById(id).orElse(null);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public List<Rule> findAll() {
		return delegate.findAll();
	}

	@Override
	public Optional<Rule> findById(long id) {
		return delegate.findById(id);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(ClassificationAggregates.RULE, id);
	}
}
