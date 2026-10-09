package dev.financas.boot.infra.config;

import java.time.Clock;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Liga o {@link BackupBeforeMigrate} ao Flyway, com os backups em {@code backups/}, ao lado do banco. */
@Configuration
public class BackupBeforeMigrateConfig {

	@Bean
	public FlywayMigrationStrategy backupBeforeMigrate(CofreDataProperties properties, Clock clock) {
		return new BackupBeforeMigrate(properties.resolveDbPath().getParent().resolve("backups"), clock);
	}
}
