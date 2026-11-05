package dev.financas.classification.infra.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.classification.application.order.SearchOrdersOfPeriodUseCase;
import dev.financas.classification.domain.order.EmailSinceMovedBack;

/**
 * O listener fino da busca do período (ADR-0045): o "desde" recuou, ou o email foi configurado, e as saídas do período
 * que ficou de fora são buscadas. Se uma busca falha, a publicação falha e o reenvio refaz o período (as já buscadas
 * são puladas).
 */
@Component
@ConditionalOnProperty(name = "cofre.email.enabled", havingValue = "true", matchIfMissing = true)
public class SearchOrdersOnSinceMovedBack {

	private final SearchOrdersOfPeriodUseCase period;

	public SearchOrdersOnSinceMovedBack(SearchOrdersOfPeriodUseCase period) {
		this.period = period;
	}

	@TransactionalEventListener
	@Async("eventos-pedidos")
	void on(EmailSinceMovedBack event) {
		period.execute(event.after(), event.before());
	}
}
