package dev.financas.classification.application.order;

import dev.financas.history.application.SourceUnavailableException;

/** A caixa do Gmail ou o modelo local está fora (ADR-0045): a publicação espera e não para até a fonte voltar. */
public class OrderSourceUnavailable extends SourceUnavailableException {

	private static final long serialVersionUID = 1L;

	public OrderSourceUnavailable(String reason) {
		super(reason);
	}
}
