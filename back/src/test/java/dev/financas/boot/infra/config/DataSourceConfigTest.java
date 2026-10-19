package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataSourceConfigTest {

	@TempDir
	Path dir;

	@Test
	void theDatabaseLivesInTheUserFolderByDefault() {
		Path expected = Path.of(System.getProperty("user.home"), ".financas", "cofre.db").toAbsolutePath();

		assertThat(new CofreDataProperties(null).resolveDbPath()).isEqualTo(expected);
		assertThat(new CofreDataProperties(" ").resolveDbPath()).isEqualTo(expected);
	}

	@Test
	void createsTheFolderAndOpensSqliteWithWalForeignKeysAndBusyTimeout() throws Exception {
		Path db = dir.resolve("dados").resolve("cofre.db");

		DataSource dataSource = new DataSourceConfig().dataSource(new CofreDataProperties(db.toString()),
				new org.springframework.mock.env.MockEnvironment());

		try (Connection c = dataSource.getConnection()) {
			assertThat(pragma(c, "journal_mode")).isEqualTo("wal");
			assertThat(pragma(c, "foreign_keys")).isEqualTo("1");
			assertThat(pragma(c, "busy_timeout")).isEqualTo("5000");
		}
		assertThat(db).exists();
	}

	private static String pragma(Connection c, String name) throws Exception {
		try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("PRAGMA " + name)) {
			rs.next();
			return rs.getString(1);
		}
	}
}
