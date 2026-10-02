package dev.financas.domain.transaction;

import java.math.BigDecimal;

/**
 * Natureza da movimentacao no extrato, independente de banco. O adapter de leitura de
 * cada banco (ex.: {@code infra.statement.SantanderStatementParser}) traduz o texto do
 * extrato para um destes valores.
 *
 * O valor da transacao tem sinal (negativo = saida, ADR-0009), e alguns tipos so fazem
 * sentido numa direcao: um Pix enviado nunca entra dinheiro. Debito no cartao (pode ser
 * estorno) e "outro" aceitam as duas.
 */
public enum TransactionKind {
	DEBIT_CARD(Flow.ANY),
	PIX_SENT(Flow.OUT),
	PIX_RECEIVED(Flow.IN),
	PIX_RETURNED(Flow.IN),
	TRANSFER_SENT(Flow.OUT),
	TRANSFER_RECEIVED(Flow.IN),
	BILL_PAYMENT(Flow.OUT),
	INVESTMENT_YIELD(Flow.IN),
	OTHER(Flow.ANY);

	private enum Flow {
		IN, OUT, ANY
	}

	private final Flow flow;

	TransactionKind(Flow flow) {
		this.flow = flow;
	}

	/** O valor (com sinal) combina com o tipo? Zero sempre combina. */
	public boolean accepts(BigDecimal amount) {
		return switch (flow) {
			case IN -> amount.signum() >= 0;
			case OUT -> amount.signum() <= 0;
			case ANY -> true;
		};
	}
}
