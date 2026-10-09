package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * Backup antes de migrar (ADR-0009): só quando há migração pendente num banco que já tem dados.
 * A migração pendente é artificial ({@code db/cofre-backup-test}, só nos testes), numa versão
 * alta ({@code V9999}) para continuar depois das migrações de verdade.
 */
class BackupBeforeMigrateTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-09T17:30:00Z"), ZoneId.of("America/Sao_Paulo"));

	@TempDir
	Path dir;

	@Test
	void backsUpTheOldVersionBeforeMigrating() throws Exception {
		Path db = dir.resolve("cofre.db");
		flyway(db, "classpath:db/cofre").migrate();

		new BackupBeforeMigrate(dir.resolve("backups"), CLOCK)
			.migrate(flyway(db, "classpath:db/cofre", "classpath:db/cofre-backup-test"));

		List<Path> backups = list(dir.resolve("backups"));
		assertThat(backups).hasSize(1);
		assertThat(backups.getFirst().getFileName().toString()).isEqualTo("cofre-20261009-173000-000Z-antes-V9999.db");
		assertThat(maxVersion(backups.getFirst())).isEqualTo(latestVersion());
		assertThat(maxVersion(db)).isEqualTo("9999");
	}

	@Test
	void namesTheBackupAfterTheLastVersionEvenWithRepeatableMigrationsPending() throws Exception {
		Path db = dir.resolve("cofre.db");
		flyway(db, "classpath:db/cofre").migrate();

		new BackupBeforeMigrate(dir.resolve("backups"), CLOCK).migrate(flyway(db, "classpath:db/cofre",
				"classpath:db/cofre-backup-test", "classpath:db/cofre-backup-test-repeatable"));

		assertThat(list(dir.resolve("backups"))).extracting(p -> p.getFileName().toString())
			.containsExactly("cofre-20261009-173000-000Z-antes-V9999.db");
	}

	@Test
	void backsUpBeforeOnlyRepeatableMigrations() throws Exception {
		Path db = dir.resolve("cofre.db");
		flyway(db, "classpath:db/cofre").migrate();

		new BackupBeforeMigrate(dir.resolve("backups"), CLOCK)
			.migrate(flyway(db, "classpath:db/cofre", "classpath:db/cofre-backup-test-repeatable"));

		assertThat(list(dir.resolve("backups"))).extracting(p -> p.getFileName().toString())
			.containsExactly("cofre-20261009-173000-000Z-antes-repetiveis.db");
	}

	@Test
	void aNewDatabaseHasNothingToProtect() throws Exception {
		Path db = dir.resolve("cofre.db");

		new BackupBeforeMigrate(dir.resolve("backups"), CLOCK).migrate(flyway(db, "classpath:db/cofre"));

		assertThat(dir.resolve("backups")).doesNotExist();
		assertThat(maxVersion(db)).isEqualTo(latestVersion());
	}

	@Test
	void aDatabaseUpToDateIsNotCopied() throws Exception {
		Path db = dir.resolve("cofre.db");
		flyway(db, "classpath:db/cofre").migrate();

		new BackupBeforeMigrate(dir.resolve("backups"), CLOCK).migrate(flyway(db, "classpath:db/cofre"));

		assertThat(dir.resolve("backups")).doesNotExist();
	}

	/** A última versão das migrações de verdade ({@code db/cofre}). */
	private static String latestVersion() {
		MigrationInfo[] all = flyway("jdbc:sqlite::memory:", "classpath:db/cofre").info().all();
		return all[all.length - 1].getVersion().getVersion();
	}

	private static Flyway flyway(Path db, String... locations) {
		return flyway("jdbc:sqlite:" + db, locations);
	}

	private static Flyway flyway(String url, String... locations) {
		return Flyway.configure().dataSource(url, null, null).locations(locations).load();
	}

	private static List<Path> list(Path dir) throws Exception {
		try (Stream<Path> files = Files.list(dir)) {
			return files.toList();
		}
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
