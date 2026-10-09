package dev.financas.classification.application.payee;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateKey;

/**
 * O repositório de favorecidos que os casos de uso recebem: grava pelo de verdade e anota no
 * histórico o antes e o depois (ADR-0016), relidos do banco.
 */
@Primary
@Component
public class RecordingPayeeRepository implements PayeeRepository {

	private final PayeeRepository delegate;

	private final ChangeRecorder recorder;

	public RecordingPayeeRepository(@Qualifier("jdbcPayeeRepository") PayeeRepository delegate,
			ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Payee save(Payee payee) {
		Payee before = payee.id() == null ? null : delegate.findById(payee.id()).orElse(null);
		Payee saved = delegate.save(payee);
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public void delete(long id) {
		Payee before = delegate.findById(id).orElse(null);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public List<Payee> findAll() {
		return delegate.findAll();
	}

	@Override
	public Optional<Payee> findById(long id) {
		return delegate.findById(id);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(ClassificationAggregates.PAYEE, id);
	}
}
