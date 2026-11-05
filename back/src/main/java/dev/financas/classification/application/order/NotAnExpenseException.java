package dev.financas.classification.application.order;

/** A transação não é gasto confirmado: não há pedido a buscar (a API responde 422). */
public class NotAnExpenseException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public NotAnExpenseException(String message) {
		super(message);
	}
}
