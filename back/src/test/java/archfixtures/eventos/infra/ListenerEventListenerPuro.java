package archfixtures.eventos.infra;

import org.springframework.context.event.EventListener;

import archfixtures.eventos.domain.EventoOk;

/** Viola a regra 4: @EventListener puro (roda antes do commit) e sem @Async. */
public class ListenerEventListenerPuro {

	@EventListener
	public void on(EventoOk event) {
	}

}
