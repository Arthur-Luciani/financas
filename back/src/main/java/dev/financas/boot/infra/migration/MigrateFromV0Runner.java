package dev.financas.boot.infra.migration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.migration.MigrateFromV0UseCase;
import dev.financas.boot.infra.config.CofreDataProperties;
import dev.financas.boot.infra.config.DatabaseBackup;

/**
 * A migração do app antigo pela linha de comando (o jar sem web; ADR-0022, já feita): com
 * {@code cofre.migration.v0-db} apontando para o {@code financas.db}, faz o backup do
 * {@code cofre.db} (em {@code backups/migracao-v0/}, fora da limpeza dos backups de schema), migra, grava o relatório ao lado do banco ({@code migracao-v0-<data>.txt}) e
 * encerra o app (com {@code cofre.migration.exit=false}, segue rodando: é o que os testes usam).
 */
@Component
@ConditionalOnProperty("cofre.migration.v0-db")
public class MigrateFromV0Runner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(MigrateFromV0Runner.class);

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	private final MigrateFromV0UseCase migration;

	private final DataSource dataSource;

	private final CofreDataProperties properties;

	private final Clock clock;

	private final ConfigurableApplicationContext context;

	private final Path v0Db;

	private final boolean exit;

	public MigrateFromV0Runner(MigrateFromV0UseCase migration, DataSource dataSource, CofreDataProperties properties,
			Clock clock, ConfigurableApplicationContext context, @Value("${cofre.migration.v0-db}") String v0Db,
			@Value("${cofre.migration.exit:true}") boolean exit) {
		this.migration = migration;
		this.dataSource = dataSource;
		this.properties = properties;
		this.clock = clock;
		this.context = context;
		this.v0Db = Path.of(v0Db);
		this.exit = exit;
	}

	@Override
	public void run(ApplicationArguments args) {
		int status = 0;
		try {
			Report report = migrate();
			System.out.println(report.text());
			System.out.println("Relatório gravado em " + report.file());
		}
		catch (RuntimeException e) {
			log.error("A migração do app antigo falhou; nada foi gravado no Cofre", e);
			System.out.println("A migração falhou e nada foi gravado no Cofre: " + e.getMessage());
			status = 1;
		}
		if (exit) {
			int code = status;
			System.exit(SpringApplication.exit(context, () -> code));
		}
	}

	/** O relatório da migração e o arquivo onde ele foi gravado. */
	record Report(Path file, String text) {
	}

	/** Faz o backup, a migração e grava o relatório. */
	Report migrate() {
		Path dir = properties.resolveDbPath().getParent();
		// numa subpasta: a limpeza dos backups antes de migrar o schema só olha a pasta de cima
		Path backup = DatabaseBackup.create(dataSource, dir.resolve("backups").resolve("migracao-v0"), "antes-migracao-v0",
				clock.instant());
		log.info("Backup do banco antes da migração: {}", backup);
		MigrateFromV0UseCase.Result result = migration.migrate(v0Db);
		LocalDateTime now = LocalDateTime.now(clock);
		Path file = dir.resolve("migracao-v0-" + STAMP.format(now) + ".txt");
		String text = MigrationReportText.render(result.report(), now);
		try {
			Files.writeString(file, text, StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não deu para gravar o relatório em " + file, e);
		}
		return new Report(file, text);
	}
}
