package dev.financas.classification.domain.order;

import java.util.Objects;

/**
 * Um pedido lido de um email: de qual leitor veio (o nome do modelo), o {@code Message-ID} do email (a única coisa do
 * email que o Cofre guarda, ADR-0042) e a data de envio, que está no {@link Order#date()}.
 */
public record ReadOrder(Order order, String reader, String messageId) {

	public ReadOrder {
		Objects.requireNonNull(order, "order must not be null");
		Objects.requireNonNull(reader, "reader must not be null");
		Objects.requireNonNull(messageId, "messageId must not be null");
	}
}
