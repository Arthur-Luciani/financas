package dev.financas.boot.infra.config;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Local do arquivo SQLite do Cofre. Por padrão fica em {@code ~/.financas/cofre.db}, fora da
 * pasta do projeto (os dados são pessoais e nunca vão para o Git), ao lado do
 * {@code financas.db} do app antigo, que fica guardado.
 *
 * Configurável por {@code cofre.data.db-path} no {@code cofre.yml}, pela variável de ambiente
 * {@code COFRE_DATA_DBPATH} ou pela propriedade da JVM equivalente.
 */
@ConfigurationProperties(prefix = "cofre.data")
public record CofreDataProperties(String dbPath) {

	public CofreDataProperties {
		if (dbPath == null || dbPath.isBlank()) {
			dbPath = Paths.get(System.getProperty("user.home"), ".financas", "cofre.db").toString();
		}
	}

	public Path resolveDbPath() {
		return Paths.get(dbPath).toAbsolutePath();
	}
}
