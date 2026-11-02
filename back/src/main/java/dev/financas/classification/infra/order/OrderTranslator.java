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

	/** A loja (ou plataforma) como aparece no nome da pasta dos esqueletos ("Mercado Livre"). */
	String store();

	/**
	 * Os rótulos que o tradutor lê no texto do email; é só o que o esqueleto mascarado deixa como está (junto com o
	 * "R$").
	 */
	java.util.List<String> labels();

	boolean handles(MailMessage message);

	Optional<Order> translate(MailMessage message);
}
