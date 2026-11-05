package archfixtures.eventos.infra;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import archfixtures.eventos.domain.EventoOk;

/** Viola a regra 5: o listener depende de um repositório. */
public class ListenerComRepositorio {

	private final FakeRepository repository = new FakeRepository();

	@Async("eventos-teste")
	@TransactionalEventListener
	public void on(EventoOk event) {
		var _ = repository.hashCode();
	}

}
