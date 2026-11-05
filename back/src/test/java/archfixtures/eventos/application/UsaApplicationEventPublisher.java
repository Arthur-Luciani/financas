package archfixtures.eventos.application;

import org.springframework.context.ApplicationEventPublisher;

/** Viola a regra 3: ApplicationEventPublisher fora de boot.infra.events. */
public class UsaApplicationEventPublisher {

	private final ApplicationEventPublisher publisher;

	public UsaApplicationEventPublisher(ApplicationEventPublisher publisher) {
		this.publisher = publisher;
	}

	public ApplicationEventPublisher publisher() {
		return publisher;
	}

}
