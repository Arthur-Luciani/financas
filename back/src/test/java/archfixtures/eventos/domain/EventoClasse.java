package archfixtures.eventos.domain;

import dev.financas.history.domain.DomainEvent;

/** Viola a regra 1: evento de domínio que não é record. */
public class EventoClasse implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long id) {
		return this;
	}

}
