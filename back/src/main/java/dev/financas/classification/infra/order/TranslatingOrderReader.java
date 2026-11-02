package dev.financas.classification.infra.order;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.OrderReader;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.ReadOrder;

/** Escolhe o tradutor pelo remetente e devolve o pedido lido, "não é comigo" ou "não consegui ler". */
@Component
class TranslatingOrderReader implements OrderReader {

	private final List<OrderTranslator> translators;

	TranslatingOrderReader(List<OrderTranslator> translators) {
		this.translators = translators;
	}

	@Override
	public Reading read(MailMessage message) {
		for (OrderTranslator translator : translators) {
			if (translator.handles(message)) {
				Optional<Order> order = translator.translate(message);
				return order.<Reading>map(
						value -> new Reading.Read(new ReadOrder(value, translator.name(), message.messageId())))
					.orElseGet(() -> new Reading.Unreadable(translator.name()));
			}
		}
		return new Reading.NotMine();
	}
}
