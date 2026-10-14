package dev.financas.boot.infra.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.stream.Stream;

import javax.sql.DataSource;

/**
 * Uma cópia do banco por dia (decisão 12 do plano da instalação), com o {@link DatabaseBackup}, numa
 * pasta só dela ({@code backups/diario/}), guardando as {@value #KEEP} mais recentes. O dia é o do
 * fuso do relógio do app. A pasta separada deixa a limpeza dos backups de antes de migrar (que só
 * olha {@code backups/}) e esta sem se cruzarem.
 */
public final class DailyBackup {

	static final int KEEP = 7;

	private static final String LABEL = "diario-";

	private final DataSource dataSource;

	private final Path dir;

	private final Clock clock;

	public DailyBackup(DataSource dataSource, Path dir, Clock clock) {
		this.dataSource = dataSource;
		this.dir = dir;
		this.clock = clock;
	}

	/** Faz a cópia de hoje, se ainda não houver; devolve o arquivo criado. */
	public Optional<Path> runIfDue() {
		String label = LABEL + LocalDate.now(clock);
		if (exists(label)) {
			return Optional.empty();
		}
		Path created = DatabaseBackup.create(dataSource, dir, label, clock.instant());
		DatabaseBackup.keepNewest(dir, KEEP);
		return Optional.of(created);
	}

	private boolean exists(String label) {
		if (!Files.isDirectory(dir)) {
			return false;
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.anyMatch(p -> p.getFileName().toString().endsWith("-" + label + ".db"));
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não foi possível ler a pasta de backups diários: " + dir, e);
		}
	}
}
