package dev.financas.infra.config;

import java.nio.file.Path;
import java.time.LocalDateTime;

import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Backup automatico antes de migrar o banco (ADR-0009). O Flyway so anda para frente e
 * algumas migracoes mudam dados; com a copia, voltar uma release e restaurar o arquivo
 * de antes.
 *
 * So copia quando ha migracao pendente num banco que ja tem dados (banco novo nao tem o
 * que proteger). Guarda as {@value #KEEP} copias mais recentes em {@code backups/}, ao
 * lado do banco.
 */
@Configuration
public class BackupBeforeMigrateConfig {

	static final int KEEP = 5;

	private static final Logger log = LoggerFactory.getLogger(BackupBeforeMigrateConfig.class);

	@Bean
	public FlywayMigrationStrategy backupBeforeMigrate(FinancasDataProperties properties) {
		Path dir = properties.resolveDbPath().getParent().resolve("backups");
		return flyway -> {
			MigrationInfoService info = flyway.info();
			MigrationInfo[] pending = info.pending();
			if (info.current() != null && pending.length > 0) {
				String target = pending[pending.length - 1].getVersion().getVersion();
				Path backup = DatabaseBackup.create(flyway.getConfiguration().getDataSource(), dir,
						"antes-V" + target, LocalDateTime.now());
				log.info("Backup antes de migrar de V{} para V{}: {}", info.current().getVersion(), target, backup);
				DatabaseBackup.keepNewest(dir, KEEP)
					.forEach(old -> log.info("Backup antigo apagado: {}", old.getFileName()));
			}
			flyway.migrate();
		};
	}
}
