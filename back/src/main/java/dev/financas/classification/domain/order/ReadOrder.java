package dev.financas.classification.domain.order;

import java.util.Objects;

/**
 * Um pedido lido de um email: de qual tradutor veio, o {@code Message-ID} do email (a única coisa do email que o Cofre
 * guarda, ADR-0042) e a assinatura do layout (nula quando o leitor não tem layout, como o fallback geral).
 */
public record ReadOrder(Order order, String translator, String messageId,
		@org.jspecify.annotations.Nullable String layout) {

	public ReadOrder {
		Objects.requireNonNull(order, "order must not be null");
		Objects.requireNonNull(translator, "translator must not be null");
		Objects.requireNonNull(messageId, "messageId must not be null");
	}

	public ReadOrder(Order order, String translator, String messageId) {
		this(order, translator, messageId, null);
	}
}
