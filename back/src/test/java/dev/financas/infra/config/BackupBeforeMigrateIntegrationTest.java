package dev.financas.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Stream;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.sqlite.SQLiteDataSource;

import dev.financas.presentation.web.WebApplication;

/**
 * Um banco parado numa versao antiga (V8) ganha um backup antes de o app migrar para a
 * ultima versao, e o backup e o banco de antes da migracao.
 */
@SpringBootTest(classes = WebApplication.class)
class BackupBeforeMigrateIntegrationTest {

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void oldDatabase(DynamicPropertyRegistry registry) {
		Path db = tempDir.resolve("financas.db");
		Flyway.configure()
			.dataSource("jdbc:sqlite:" + db, null, null)
			.locations("classpath:db/migration")
			.target("8")
			.load()
			.migrate();
		registry.add("financas.data.db-path", db::toString);
	}

	@Test
	void backsUpTheOldVersionBeforeMigrating() throws Exception {
		List<Path> backups;
		try (Stream<Path> files = Files.list(tempDir.resolve("backups"))) {
			backups = files.toList();
		}
		String latest = maxVersion(tempDir.resolve("financas.db"));
		assertThat(latest).isNotEqualTo("8");
		assertThat(backups).hasSize(1);
		assertThat(backups.getFirst().getFileName().toString()).startsWith("financas-")
			.endsWith("-antes-V" + latest + ".db");
		assertThat(maxVersion(backups.getFirst())).isEqualTo("8");
	}

	private static String maxVersion(Path db) throws Exception {
		SQLiteDataSource dataSource = new SQLiteDataSource();
		dataSource.setUrl("jdbc:sqlite:" + db);
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
				ResultSet rs = s.executeQuery(
						"SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1")) {
			rs.next();
			return rs.getString(1);
		}
	}
}
