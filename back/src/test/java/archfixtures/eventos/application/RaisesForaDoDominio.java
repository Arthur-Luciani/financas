package archfixtures.eventos.application;

import java.util.List;

import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;

/** Viola a regra 6: entidade com eventos fora do domain e sem equals/hashCode. */
public class RaisesForaDoDominio implements Raises {

	@Override
	public List<DomainEvent> events() {
		return List.of();
	}

}
