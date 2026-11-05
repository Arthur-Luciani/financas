package dev.financas.history.application;

/**
 * A fonte de um trabalho em segundo plano está fora (Gmail, Ollama ou BrasilAPI indisponíveis). Diferente do erro do
 * próprio item: a publicação do evento nunca para por causa dela, e é reenviada com espera até a fonte voltar
 * (ADR-0045). Os casos de uso lançam uma subclasse; qualquer outra exceção do listener é erro do item.
 */
public class SourceUnavailableException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public SourceUnavailableException(String message) {
		super(message);
	}

	public SourceUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
