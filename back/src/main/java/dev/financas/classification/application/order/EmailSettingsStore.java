package dev.financas.classification.application.order;

import org.jspecify.annotations.Nullable;

/**
 * A configuração do email e do modelo local (port, ADR-0044): o estado sem segredo e a gravação. A implementação
 * grava o {@code email.properties} ao lado do banco; o arquivo continua sendo a fonte.
 */
public interface EmailSettingsStore {

	State state();

	void save(Update update);

	/** Lança {@link IllegalStateException} se a configuração não pode ser mudada (a demonstração). */
	default void ensureEditable() {
	}

	/**
	 * O estado sem segredo.
	 *
	 * @param passwordConfigured a {@code senhaDeApp} existe (o valor nunca sai)
	 * @param ollama             o endereço do Ollama que vale agora (o do arquivo ou o padrão)
	 * @param model              o modelo que vale agora (o do arquivo ou o padrão)
	 */
	record State(String user, boolean passwordConfigured, String since, String ignore, String ollama, String model,
			String file) {
	}

	/**
	 * O que gravar: {@code null} mantém o que está no arquivo; {@code ""} apaga a chave (menos o modelo, que o caso de uso não deixa vazio). A senha nula ou vazia mantém
	 * a gravada.
	 */
	record Update(@Nullable String user, @Nullable String appPassword, @Nullable String since,
			@Nullable String ignore, @Nullable String ollama, @Nullable String model) {

		@Override
		public String toString() {
			return "Update[user=" + user + ", appPassword=***]";
		}
	}
}
