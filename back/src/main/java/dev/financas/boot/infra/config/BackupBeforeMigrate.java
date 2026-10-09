package dev.financas.boot.infra.config;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import java.util.Objects;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;

/**
 * Backup automático antes de migrar o banco (ADR-0009). O Flyway só anda para frente e algumas
 * migrações mudam dados; com a cópia, voltar uma release é restaurar o arquivo de antes.
 *
 * Só copia quando há migração pendente num banco que já tem dados (banco novo não tem o que
 * proteger). Guarda as {@value #KEEP} cópias mais recentes.
 */
final class BackupBeforeMigrate implements FlywayMigrationStrategy {

	static final int KEEP = 5;

	private static final Logger log = LoggerFactory.getLogger(BackupBeforeMigrate.class);

	private final Path dir;

	private final Clock clock;

	BackupBeforeMigrate(Path dir, Clock clock) {
		this.dir = dir;
		this.clock = clock;
	}

	@Override
	public void migrate(Flyway flyway) {
		MigrationInfoService info = flyway.info();
		MigrationInfo[] pending = info.pending();
		if (info.current() != null && pending.length > 0) {
			String label = label(pending);
			Path backup = DatabaseBackup.create(flyway.getConfiguration().getDataSource(), dir, label, clock.instant());
			log.info("Backup antes de migrar a partir da V{} ({}): {}", info.current().getVersion(), label, backup);
			DatabaseBackup.keepNewest(dir, KEEP).forEach(old -> log.info("Backup antigo apagado: {}", old.getFileName()));
		}
		flyway.migrate();
	}

	/**
	 * "antes-V" + a última versão pendente. Migrações repetíveis ({@code R__}) não têm versão e vêm
	 * depois das versionadas; se só elas estão pendentes, "antes-repetiveis".
	 */
	private static String label(MigrationInfo[] pending) {
		return Arrays.stream(pending)
			.map(MigrationInfo::getVersion)
			.filter(Objects::nonNull)
			.reduce((first, second) -> second)
			.map(version -> "antes-V" + version.getVersion())
			.orElse("antes-repetiveis");
	}
}
