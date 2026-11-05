package archfixtures.eventos.application;

import dev.financas.history.application.DomainEventPublisher;

/** Viola a regra 2: caso de uso que usa o DomainEventPublisher. */
public class CasoDeUsoQuePublica {

	private final DomainEventPublisher publisher;

	public CasoDeUsoQuePublica(DomainEventPublisher publisher) {
		this.publisher = publisher;
	}

	public DomainEventPublisher publisher() {
		return publisher;
	}

}
