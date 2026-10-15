package dev.financas.boot.infra.config;

import java.nio.file.Path;
import java.time.Clock;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Liga o {@link DailyBackup} quando {@code cofre.backup.daily.enabled} (o serviço do Windows liga; o
 * desenvolvimento e os testes, não). Confere um minuto depois da subida, o que recupera o dia
 * perdido com o PC desligado (ADR-0025, item 11, contrato 3), e depois a cada hora.
 */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty("cofre.backup.daily.enabled")
public class DailyBackupConfig {

	private static final Logger log = LoggerFactory.getLogger(DailyBackupConfig.class);

	private final DailyBackup backup;

	DailyBackupConfig(DataSource dataSource, CofreDataProperties properties, Clock clock) {
		Path dir = properties.resolveDbPath().getParent().resolve("backups").resolve("diario");
		this.backup = new DailyBackup(dataSource, dir, clock);
	}

	@Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
	void run() {
		try {
			backup.runIfDue().ifPresent(file -> log.info("Backup diário do banco: {}", file));
		}
		catch (RuntimeException e) {
			log.warn("Backup diário do banco falhou: {}", e.getMessage(), e);
		}
	}
}
