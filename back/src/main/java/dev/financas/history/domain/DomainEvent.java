package dev.financas.history.domain;

/**
 * Um fato que aconteceu no domínio, com os dados dele (ADR-0045). Nasce na entidade, no método que muda o estado, e o
 * repositório que grava a entidade o publica. Cada evento é um record em {@code domain}.
 *
 * A entidade nova só ganha o id depois do {@code save}; o repositório chama {@link #withAggregateId(long)} antes de
 * publicar, e o evento que já traz o id devolve a si mesmo.
 */
public interface DomainEvent {

	/** O mesmo evento com o id do agregado que o gerou (o de uma entidade nova só existe depois do {@code save}). */
	DomainEvent withAggregateId(long id);
}
