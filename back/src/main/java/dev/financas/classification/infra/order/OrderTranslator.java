package dev.financas.classification.infra.order;

import java.util.Optional;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * Lê o pedido de uma loja (ou plataforma) a partir do email. {@link #handles} diz se o remetente é dele;
 * {@link #translate} devolve vazio quando o email é dele mas não é um pedido que ele leia (aviso de envio, layout novo).
 */
interface OrderTranslator {

	/** O nome guardado no resultado ("mercado-livre"). */
	String name();

	boolean handles(MailMessage message);

	Optional<Order> translate(MailMessage message);
}
