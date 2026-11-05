package archfixtures.eventos.domain;

import dev.financas.history.domain.DomainEvent;

/** Evento correto, usado pelos listeners ruins. */
public record EventoOk(long id) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long newId) {
		return new EventoOk(newId);
	}

}
