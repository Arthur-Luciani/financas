package dev.financas.boot.application.health;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** O app está de pé: versão, banco migrado e memória em uso. */
@Component
public class GetHealthUseCase {

	private final SystemStatus status;

	public GetHealthUseCase(SystemStatus status) {
		this.status = status;
	}

	public Health get() {
		return new Health("ok", status.version(), status.schemaVersion().orElse(null), status.memoryMb(), status.demo());
	}

	/**
	 * O estado da instalação, como o health responde.
	 *
	 * @param db a última migração aplicada ao banco, {@code null} se nenhuma
	 * @param memoryMb a memória da JVM em uso, em MB (o que um hub do Domus lê; ADR-0025, item 11)
	 * @param demo {@code true} só no perfil de demonstração, com dados fictícios (ADR-0024); o front mostra a faixa
	 */
	public record Health(String status, String version, @Nullable String db, long memoryMb, boolean demo) {
	}
}
