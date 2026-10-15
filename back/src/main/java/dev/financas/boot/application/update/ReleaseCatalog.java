package dev.financas.boot.application.update;

import java.util.List;

import dev.financas.boot.domain.update.Release;

/** Port: as releases publicadas do app (no GitHub, com o token fino; ADR-0025, item 8). */
public interface ReleaseCatalog {

	/**
	 * As releases mais recentes, da mais nova para a mais velha.
	 *
	 * @throws CatalogException sem token, com o token recusado ou com o catálogo fora do ar
	 */
	List<Release> releases();

	/** Onde fica o token (o que o painel "Sobre" mostra para configurar). */
	String tokenLocation();

	/** Por que o catálogo não respondeu. */
	class CatalogException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		public enum Kind {
			NO_TOKEN, TOKEN_REJECTED, UNAVAILABLE
		}

		private final Kind kind;

		public CatalogException(Kind kind, String message) {
			super(message);
			this.kind = kind;
		}

		public CatalogException(Kind kind, String message, Throwable cause) {
			super(message, cause);
			this.kind = kind;
		}

		public Kind kind() {
			return kind;
		}
	}
}
