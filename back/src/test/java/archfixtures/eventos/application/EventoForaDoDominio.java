package archfixtures.eventos.application;

import dev.financas.history.domain.DomainEvent;

/** Viola a regra 1: evento de domínio fora do pacote domain. */
public record EventoForaDoDominio(long id) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long newId) {
		return new EventoForaDoDominio(newId);
	}

}
