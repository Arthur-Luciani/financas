package dev.financas.application.statement;

/** O arquivo enviado nao e um extrato que o sistema saiba ler. */
public class UnreadableStatementException extends RuntimeException {

	public UnreadableStatementException(String message) {
		super(message);
	}

	public UnreadableStatementException(String message, Throwable cause) {
		super(message, cause);
	}
}
