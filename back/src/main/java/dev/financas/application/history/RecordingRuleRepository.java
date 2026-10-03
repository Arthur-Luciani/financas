package dev.financas.application.history;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.rule.Rule;

/**
 * O repositorio de regras que os casos de uso recebem: grava pelo repositorio de verdade e
 * anota no historico a regra antes e depois (ADR-0012, item 8), inclusive quando ela e
 * criada ou excluida.
 */
@Primary
@Component
class RecordingRuleRepository implements RuleRepository {

	private final RuleRepository delegate;
	private final ChangeRecorder recorder;

	RecordingRuleRepository(@Qualifier("jdbcRuleRepository") RuleRepository delegate, ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Rule save(Rule rule) {
		Rule before = rule.id() == null ? null : delegate.findById(rule.id()).orElse(null);
		Rule saved = delegate.save(rule);
		recorder.ruleChanged(saved.id(), before, saved);
		return saved;
	}

	@Override
	public void deleteById(long id) {
		Optional<Rule> before = delegate.findById(id);
		delegate.deleteById(id);
		before.ifPresent(r -> recorder.ruleChanged(id, r, null));
	}

	@Override
	public Rule restore(Rule rule) {
		Rule before = delegate.findById(rule.id()).orElse(null);
		Rule saved = delegate.restore(rule);
		recorder.ruleChanged(saved.id(), before, saved);
		return saved;
	}

	@Override
	public Optional<Rule> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public List<Rule> findAll() {
		return delegate.findAll();
	}
}
