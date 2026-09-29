package dev.financas.infra.config;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Local do arquivo SQLite. Por padrao fica em {@code ~/.financas/financas.db}, fora da
 * pasta do projeto (os dados sao pessoais e nunca devem ir para o Git).
 *
 * Configuravel via {@code financas.data.db-path} em {@code application.yml} ou pela
 * variavel de ambiente/propriedade JVM equivalente.
 */
@ConfigurationProperties(prefix = "financas.data")
public record FinancasDataProperties(String dbPath) {

	public FinancasDataProperties {
		if (dbPath == null || dbPath.isBlank()) {
			dbPath = defaultDbPath();
		}
	}

	public Path resolveDbPath() {
		return Paths.get(dbPath).toAbsolutePath();
	}

	private static String defaultDbPath() {
		String userHome = System.getProperty("user.home");
		return Paths.get(userHome, ".financas", "financas.db").toString();
	}
}
