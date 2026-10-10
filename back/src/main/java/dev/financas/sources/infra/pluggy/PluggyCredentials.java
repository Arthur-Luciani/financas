package dev.financas.sources.infra.pluggy;

/**
 * As credenciais da aplicação no Pluggy. Nunca vão para o banco nem para o log: o {@code toString}
 * esconde o segredo.
 */
public record PluggyCredentials(String clientId, String clientSecret) {

	public PluggyCredentials {
		if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
			throw new IllegalArgumentException("Credenciais do Pluggy incompletas");
		}
		clientId = clientId.strip();
		clientSecret = clientSecret.strip();
	}

	@Override
	public String toString() {
		return "PluggyCredentials[clientId=" + clientId + ", clientSecret=***]";
	}
}
