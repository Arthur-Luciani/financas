package dev.financas.classification.infra.order;

import org.springframework.stereotype.Repository;

import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.application.order.SearchWindowRepository;
import dev.financas.classification.domain.order.SearchWindow;
import dev.financas.history.application.DomainEventPublisher;

/**
 * A janela da busca de pedidos, lida da configuração do email (o {@code email.properties} é a fonte e a
 * {@code EmailSettings} o grava). Publica os eventos da janela (ADR-0045).
 */
@Repository
public class EmailSearchWindowRepository implements SearchWindowRepository {

	private final OrderSettings settings;

	private final DomainEventPublisher events;

	public EmailSearchWindowRepository(OrderSettings settings, DomainEventPublisher events) {
		this.settings = settings;
		this.events = events;
	}

	@Override
	public SearchWindow current() {
		return new SearchWindow(settings.current().map(OrderSettings.Search::since).orElse(null));
	}

	@Override
	public void save(SearchWindow window) {
		// o evento leva as datas; não há id de agregado
		events.publishAll(window, 0);
	}
}
