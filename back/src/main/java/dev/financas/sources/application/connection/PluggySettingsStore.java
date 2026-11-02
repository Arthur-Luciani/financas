package dev.financas.sources.application.connection;

import org.jspecify.annotations.Nullable;

/**
 * A configuração do Pluggy (port, ADR-0044): o estado sem segredo, a gravação e o teste de conexão. A implementação
 * grava o {@code pluggy.properties} ao lado do banco; o arquivo continua sendo a fonte.
 */
public interface PluggySettingsStore {

	/** O estado atual, sem o segredo. */
	State state();

	/** Grava os campos que vieram (veja {@link Update}); o resto do arquivo fica como está. */
	void save(Update update);

	/** Autentica no Pluggy com as credenciais gravadas e diz o resultado em português. */
	TestResult test();

	/** Lança {@link IllegalStateException} se a configuração não pode ser mudada (a demonstração). */
	default void ensureEditable() {
	}

	/**
	 * O estado sem segredo.
	 *
	 * @param secretConfigured o {@code clientSecret} existe (o valor nunca sai)
	 * @param file             o arquivo das credenciais
	 * @param fromEnvironment  as credenciais vêm das variáveis de ambiente, que valem antes do arquivo
	 */
	record State(String clientId, boolean secretConfigured, String itemId, String since, String file,
			boolean fromEnvironment) {
	}

	/**
	 * O que gravar: {@code null} mantém o que está no arquivo; {@code ""} apaga a chave. O {@code clientSecret} nulo
	 * ou vazio mantém o gravado (a tela nunca o recebe de volta).
	 */
	record Update(@Nullable String clientId, @Nullable String clientSecret, @Nullable String itemId,
			@Nullable String since) {

		@Override
		public String toString() {
			return "Update[clientId=" + clientId + ", clientSecret=***, itemId=" + itemId + ", since=" + since + "]";
		}
	}

	record TestResult(boolean ok, String message) {
	}
}
