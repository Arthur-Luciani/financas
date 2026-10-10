package dev.financas.sources.application.sync;

/**
 * A fonte não respondeu, recusou a credencial ou devolveu algo que não dá para ler. A mensagem é para
 * o usuário (em português) e nunca traz a credencial.
 */
public class SourceException extends RuntimeException {

	public SourceException(String message) {
		super(message);
	}

	public SourceException(String message, Throwable cause) {
		super(message, cause);
	}
}
