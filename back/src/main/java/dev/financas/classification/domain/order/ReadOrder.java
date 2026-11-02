package dev.financas.classification.domain.order;

import java.util.Objects;

/**
 * Um pedido lido de um email: de qual tradutor veio e o {@code Message-ID} do email (a única coisa do email que o Cofre
 * guarda, ADR-0042).
 */
public record ReadOrder(Order order, String translator, String messageId) {

	public ReadOrder {
		Objects.requireNonNull(order, "order must not be null");
		Objects.requireNonNull(translator, "translator must not be null");
		Objects.requireNonNull(messageId, "messageId must not be null");
	}
}
