package dev.financas.boot.application.health;

import org.springframework.stereotype.Component;

/** O app está de pé: versão e banco migrado. */
@Component
public class GetHealthUseCase {

	private final SystemStatus status;

	public GetHealthUseCase(SystemStatus status) {
		this.status = status;
	}

	public Health get() {
		return new Health("ok", status.version(), status.schemaVersion().orElse(null));
	}

	/** @param db a última migração aplicada ao banco, {@code null} se nenhuma */
	public record Health(String status, String version, String db) {
	}
}
