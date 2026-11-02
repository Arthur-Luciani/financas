package dev.financas.classification.application.order;

import dev.financas.classification.domain.order.ReadOrder;

/** Lê o pedido de um email (port): escolhe o tradutor pelo remetente. */
public interface OrderReader {

	Reading read(MailMessage message);

	sealed interface Reading {

		record Read(ReadOrder order) implements Reading {
		}

		/** Nenhum tradutor é deste remetente. */
		record NotMine() implements Reading {
		}

		/** O tradutor é deste remetente, mas o email não é um pedido que ele leia (aviso de envio, layout novo). */
		record Unreadable(String translator, @org.jspecify.annotations.Nullable String layout) implements Reading {

			public Unreadable(String translator) {
				this(translator, null);
			}
		}
	}
}
