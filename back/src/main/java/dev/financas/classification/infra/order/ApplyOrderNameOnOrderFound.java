package dev.financas.classification.infra.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.classification.application.order.ApplyOrderNameUseCase;
import dev.financas.classification.domain.order.OrderFound;

/** O listener fino do nome do pedido (ADR-0045): depois do commit do "achou", dá o nome à transação. */
@Component
@ConditionalOnProperty(name = "cofre.email.enabled", havingValue = "true", matchIfMissing = true)
public class ApplyOrderNameOnOrderFound {

	private final ApplyOrderNameUseCase names;

	public ApplyOrderNameOnOrderFound(ApplyOrderNameUseCase names) {
		this.names = names;
	}

	@TransactionalEventListener
	@Async("eventos-pedidos")
	void on(OrderFound event) {
		if (event.transactionId() != null) {
			names.execute(event.transactionId());
		}
	}
}
