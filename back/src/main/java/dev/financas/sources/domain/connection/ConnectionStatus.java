package dev.financas.sources.domain.connection;

/** O estado de uma conexão com a fonte. */
public enum ConnectionStatus {

	/** Ainda não sincronizou. */
	NEW("nova"),
	OK("em dia"),
	/** A fonte está atualizando agora: o que ela tem pode estar pela metade. */
	UPDATING("atualizando"),
	/** A fonte não conseguiu entrar no banco: o usuário precisa reconectar (no Meu Pluggy). */
	LOGIN_ERROR("erro de login"),
	/** A última atualização da fonte falhou; os dados que ela tem estão velhos. */
	OUTDATED("desatualizada");

	private final String label;

	ConnectionStatus(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
