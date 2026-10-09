package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class DatabaseBackupTest {

	@TempDir
	Path dir;

	@Test
	void copiesTheDataAndKeepsOnlyTheNewest() throws Exception {
		SQLiteDataSource dataSource = new SQLiteDataSource();
		dataSource.setUrl("jdbc:sqlite:" + dir.resolve("cofre.db"));
		execute(dataSource, "CREATE TABLE t (v TEXT)", "INSERT INTO t VALUES ('futebol')");

		Path backups = dir.resolve("backups");
		LocalDateTime start = LocalDateTime.of(2026, 10, 9, 14, 0);
		Path first = null;
		for (int i = 0; i < 7; i++) {
			Path created = DatabaseBackup.create(dataSource, backups, "antes-V" + (2 + i), start.plusMinutes(i));
			first = first == null ? created : first;
		}
		List<Path> deleted = DatabaseBackup.keepNewest(backups, 5);

		assertThat(deleted).hasSize(2).contains(first);
		try (Stream<Path> left = Files.list(backups)) {
			assertThat(left.map(p -> p.getFileName().toString()).sorted().toList()).hasSize(5)
				.first()
				.isEqualTo("cofre-20261009-140200-000-antes-V4.db");
		}

		SQLiteDataSource copy = new SQLiteDataSource();
		copy.setUrl("jdbc:sqlite:" + backups.resolve("cofre-20261009-140600-000-antes-V8.db"));
		try (Connection c = copy.getConnection(); Statement s = c.createStatement();
				ResultSet rs = s.executeQuery("SELECT v FROM t")) {
			assertThat(rs.next()).isTrue();
			assertThat(rs.getString(1)).isEqualTo("futebol");
		}
	}

	@Test
	void leavesOtherFilesInTheFolderAlone() throws Exception {
		Path backups = Files.createDirectories(dir.resolve("backups"));
		Path oldApp = Files.createFile(backups.resolve("financas-20261001-100000-000-antes-V9.db"));

		DatabaseBackup.keepNewest(backups, 0);

		assertThat(oldApp).exists();
	}

	private static void execute(SQLiteDataSource dataSource, String... sql) throws SQLException {
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			for (String each : sql) {
				s.execute(each);
			}
		}
	}
}
