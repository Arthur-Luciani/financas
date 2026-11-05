package archfixtures.eventos.infra;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import archfixtures.eventos.domain.EventoOk;

/** Viola a regra 4: @Async sem executor nomeado. */
public class ListenerSemExecutor {

	@Async
	@TransactionalEventListener
	public void on(EventoOk event) {
	}

}
