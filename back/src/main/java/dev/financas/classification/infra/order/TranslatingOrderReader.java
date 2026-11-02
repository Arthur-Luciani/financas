package dev.financas.classification.infra.order;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.OrderReader;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.ReadOrder;

/**
 * Escolhe o tradutor pelo remetente e devolve o pedido lido ou "não consegui ler"; remetente sem tradutor vai para o
 * fallback geral ({@link GenericOrderReader}), que também diz "não consegui ler" (tradutor {@code generic}).
 */
@Component
class TranslatingOrderReader implements OrderReader {

	private final List<OrderTranslator> translators;

	private final GenericOrderReader fallback;

	TranslatingOrderReader(List<OrderTranslator> translators, GenericOrderReader fallback) {
		this.translators = translators;
		this.fallback = fallback;
	}

	@Override
	public Reading read(MailMessage message) {
		for (OrderTranslator translator : translators) {
			if (translator.handles(message)) {
				Optional<Order> order = translator.translate(message);
				String layout = layoutOf(message);
				return order.<Reading>map(value -> new Reading.Read(
						new ReadOrder(value, translator.name(), message.messageId(), layout)))
					.orElseGet(() -> new Reading.Unreadable(translator.name(), layout));
			}
		}
		return fallback.read(message)
			.<Reading>map(Reading.Read::new)
			.orElseGet(() -> new Reading.Unreadable(GenericOrderReader.NAME));
	}

	/** A assinatura é só diagnóstico: se não sai, o pedido já lido segue sem ela. */
	private static @org.jspecify.annotations.Nullable String layoutOf(MailMessage message) {
		try {
			return LayoutSignature.of(message.html());
		}
		catch (RuntimeException e) {
			return null;
		}
	}
}
