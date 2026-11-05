package dev.financas.classification.application.company;

import dev.financas.history.application.SourceUnavailableException;

/** A BrasilAPI não respondeu agora (rede, limite, erro do servidor): fonte fora, a publicação espera e não para (ADR-0045). */
public class CompanyRegistryUnavailable extends SourceUnavailableException {

	private static final long serialVersionUID = 1L;

	public CompanyRegistryUnavailable(String reason) {
		super("BrasilAPI indisponível: " + reason);
	}
}
