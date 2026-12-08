package dev.financas.classification.application.payee;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;

/**
 * O repositório de favorecidos que os casos de uso recebem: grava pelo de verdade e anota no
 * histórico o antes e o depois (ADR-0016), relidos do banco. Carimba o favorecido (ADR-0033, item 3):
 * criado agora, ou mudado agora se o que ele decide mudou. Depois de gravar, publica os eventos do favorecido que
 * chegou (ADR-0045); o devolvido vem sem eles.
 */
@Primary
@Component
public class RecordingPayeeRepository implements PayeeRepository {

	private final PayeeRepository delegate;

	private final ChangeRecorder recorder;

	private final Clock clock;

	private final DomainEventPublisher events;

	public RecordingPayeeRepository(@Qualifier("jdbcPayeeRepository") PayeeRepository delegate,
			ChangeRecorder recorder, Clock clock, DomainEventPublisher events) {
		this.delegate = delegate;
		this.recorder = recorder;
		this.clock = clock;
		this.events = events;
	}

	@Override
	public Payee save(Payee payee) {
		Payee before = payee.id() == null ? null : before(payee.id());
		Payee saved = delegate.save(stamped(payee, before));
		recorder.changed(key(saved.id()), before, saved);
		events.publishAll(payee, saved.id());
		return saved;
	}

	@Override
	public void delete(long id) {
		Payee before = before(id);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public int count() {
		return delegate.count();
	}

	@Override
	public List<Payee> findAfter(long afterId, int limit) {
		return delegate.findAfter(afterId, limit);
	}

	@Override
	public List<Payee> findAll() {
		return delegate.findAll();
	}

	@Override
	public Optional<Payee> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public List<Payee> findOwners(Collection<PayeeIdentifier> identifiers) {
		return delegate.findOwners(identifiers);
	}

	@Override
	public List<Payee> findByIds(Collection<Long> ids) {
		return delegate.findByIds(ids);
	}

	private Payee stamped(Payee payee, Payee before) {
		if (before == null) {
			return payee.withStamp(Stamp.createdAt(clock.instant()));
		}
		return payee.withStamp(before.decidesTheSameAs(payee) ? before.stamp() : Stamp.changed(before.stamp(), clock.instant()));
	}

	/**
	 * O antes: o último depois que a alteração aberta já tem, ou, se ele ainda não mudou nela, o que está no banco (o
	 * primeiro antes sempre vem do banco, ADR-0016; #565).
	 */
	private Payee before(long id) {
		Optional<AggregateChange> open = recorder.openChange(key(id));
		return open.isPresent() ? (Payee) open.get().after() : delegate.findById(id).orElse(null);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(ClassificationAggregates.PAYEE, id);
	}
}
