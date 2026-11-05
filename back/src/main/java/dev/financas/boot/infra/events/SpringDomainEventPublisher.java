package dev.financas.boot.infra.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import dev.financas.history.application.DomainEventPublisher;
import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;

/**
 * O {@link DomainEventPublisher} sobre o {@link ApplicationEventPublisher} do Spring (ADR-0045). O registro de publicações
 * do Spring Modulith guarda a publicação na transação ativa e só entrega depois do commit; sem transação não há o que
 * guardar, então recusa.
 */
@Component
class SpringDomainEventPublisher implements DomainEventPublisher {

	private final ApplicationEventPublisher publisher;

	SpringDomainEventPublisher(ApplicationEventPublisher publisher) {
		this.publisher = publisher;
	}

	@Override
	public void publish(DomainEvent event) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Evento publicado fora de uma transação: " + event);
		}
		publisher.publishEvent(event);
	}

	@Override
	public void publishAll(Raises entity, long aggregateId) {
		for (DomainEvent event : entity.events()) {
			publish(event.withAggregateId(aggregateId));
		}
	}
}
