package dev.financas.application.history;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.domain.payee.Payee;

/**
 * O repositorio de favorecidos que os casos de uso recebem: grava pelo repositorio de
 * verdade e anota no historico a fotografia do cadastro antes e depois (ADR-0010),
 * inclusive quando ele e criado ou deixa de existir.
 */
@Primary
@Component
class RecordingPayeeRepository implements PayeeRepository {

	private final PayeeRepository delegate;
	private final ChangeRecorder recorder;

	RecordingPayeeRepository(@Qualifier("jdbcPayeeRepository") PayeeRepository delegate, ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Payee save(Payee payee) {
		Payee before = payee.id() == null ? null : delegate.findById(payee.id()).orElse(null);
		Payee saved = delegate.save(payee);
		recorder.payeeChanged(saved.id(), before, saved);
		return saved;
	}

	@Override
	public void deleteById(long id) {
		Optional<Payee> before = delegate.findById(id);
		delegate.deleteById(id);
		before.ifPresent(p -> recorder.payeeChanged(id, p, null));
	}

	@Override
	public Payee restore(Payee payee) {
		Payee before = delegate.findById(payee.id()).orElse(null);
		Payee saved = delegate.restore(payee);
		recorder.payeeChanged(saved.id(), before, saved);
		return saved;
	}

	@Override
	public Optional<Payee> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public Optional<Payee> findByKey(String key) {
		return delegate.findByKey(key);
	}

	@Override
	public List<Payee> findAll() {
		return delegate.findAll();
	}
}
