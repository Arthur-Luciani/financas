package dev.financas.history.application;

import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;

/**
 * Publica eventos de domínio (ADR-0045). Só o repositório que grava a entidade o usa, depois do {@code save}, e sempre
 * dentro da transação do caso de uso: o registro de publicações guarda o evento na mesma transação e só o entrega depois
 * do commit. Fora de transação, recusa com {@link IllegalStateException}.
 */
public interface DomainEventPublisher {

	void publish(DomainEvent event);

	/** Publica os eventos da entidade, cada um com o id do agregado já preenchido. */
	void publishAll(Raises entity, long aggregateId);
}
