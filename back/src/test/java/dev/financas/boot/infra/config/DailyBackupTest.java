package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * O backup diário do serviço (decisão 12 do plano da instalação): uma cópia por dia, no dia do
 * fuso do relógio do app, em {@code backups/diario/}, guardando 7, sem tocar nos backups de antes
 * de migrar.
 */
class DailyBackupTest {

	private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

	@TempDir
	Path dir;

	private SQLiteDataSource dataSource;

	private Path daily;

	@BeforeEach
	void database() throws SQLException {
		dataSource = new SQLiteDataSource();
		dataSource.setUrl("jdbc:sqlite:" + dir.resolve("cofre.db"));
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			s.execute("CREATE TABLE t (v TEXT)");
		}
		daily = dir.resolve("backups").resolve("diario");
	}

	@Test
	void makesOneCopyPerDay() throws Exception {
		Instant morning = Instant.parse("2026-10-14T11:00:00Z");

		assertThat(backup(morning).runIfDue()).isPresent();
		assertThat(backup(morning.plusSeconds(3600)).runIfDue()).isEmpty();
		assertThat(backup(morning.plusSeconds(8 * 3600)).runIfDue()).isEmpty();

		assertThat(files(daily)).hasSize(1).first().asString().endsWith("-diario-2026-10-14.db");
	}

	@Test
	void theDayIsTheLocalOne() throws Exception {
		// 23h30 em São Paulo do dia 14 já é dia 15 em UTC: a cópia é do 14
		backup(Instant.parse("2026-10-15T02:30:00Z")).runIfDue();

		assertThat(files(daily)).hasSize(1).first().asString().endsWith("-diario-2026-10-14.db");
	}

	@Test
	void keepsTheLastSeven() throws Exception {
		Instant first = Instant.parse("2026-10-01T12:00:00Z");
		for (int day = 0; day < 9; day++) {
			backup(first.plusSeconds(day * 86_400L)).runIfDue();
		}

		List<String> left = files(daily);
		assertThat(left).hasSize(7);
		assertThat(left.getFirst()).endsWith("-diario-2026-10-03.db");
		assertThat(left.getLast()).endsWith("-diario-2026-10-09.db");
	}

	@Test
	void leavesTheBackupsBeforeMigratingAlone() throws Exception {
		Path backups = dir.resolve("backups");
		DatabaseBackup.create(dataSource, backups, "antes-V7", Instant.parse("2026-09-01T12:00:00Z"));

		Instant first = Instant.parse("2026-10-01T12:00:00Z");
		for (int day = 0; day < 9; day++) {
			backup(first.plusSeconds(day * 86_400L)).runIfDue();
		}

		assertThat(files(backups)).containsExactly("cofre-20260901-120000-000Z-antes-V7.db");
	}

	private DailyBackup backup(Instant now) {
		return new DailyBackup(dataSource, daily, Clock.fixed(now, SAO_PAULO));
	}

	private static List<String> files(Path folder) throws Exception {
		try (Stream<Path> list = Files.list(folder)) {
			return list.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
		}
	}
}
