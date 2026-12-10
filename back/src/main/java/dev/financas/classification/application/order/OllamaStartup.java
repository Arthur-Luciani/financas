package dev.financas.classification.application.order;

/**
 * A opção "Ligar o Ollama quando o PC ligar" (port, ADR-0054): a pessoa a muda em Sistema, e a bandeja só a lê, pela
 * consulta que já faz à API, quando entra no Windows. A implementação grava no {@code email.properties}, ao lado das
 * chaves do Ollama; sem a chave, a opção está desligada.
 */
public interface OllamaStartup {

	/** A bandeja deve subir o servidor do Ollama quando entrar no Windows? */
	boolean onLogin();

	void saveOnLogin(boolean enabled);

	/** Lança {@link IllegalStateException} se a opção não pode ser mudada (a demonstração). */
	default void ensureChangeable() {
	}
}
