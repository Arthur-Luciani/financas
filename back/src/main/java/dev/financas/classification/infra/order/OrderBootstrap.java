package dev.financas.classification.infra.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Na subida, roda a tarefa única que publica a busca dos gastos pendentes de antes dos eventos (ADR-0045, item 12). */
@Component
@ConditionalOnProperty(name = "cofre.email.enabled", havingValue = "true", matchIfMissing = true)
public class OrderBootstrap {

	private static final Logger log = LoggerFactory.getLogger(OrderBootstrap.class);

	private final PendingOrdersRepository pending;

	public OrderBootstrap(PendingOrdersRepository pending) {
		this.pending = pending;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onReady() {
		try {
			int published = pending.publishOnce();
			if (published > 0) {
				log.info("Pedidos do email: {} gastos pendentes publicados", published);
			}
		}
		catch (RuntimeException e) {
			log.warn("A tarefa pedidos-pendentes falhou: {}", e.getMessage());
		}
	}
}
