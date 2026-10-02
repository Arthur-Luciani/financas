package dev.financas.infra.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

import javax.sql.DataSource;

/**
 * Copia do arquivo SQLite para {@code backups/}, ao lado do banco, mantendo so as mais
 * recentes. Usa {@code VACUUM INTO}, que grava uma copia consistente mesmo com conexoes
 * abertas (copiar o arquivo direto pode pegar o WAL pela metade).
 */
final class DatabaseBackup {

	static final String PREFIX = "financas-";

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

	private DatabaseBackup() {
	}

	/**
	 * @param label o motivo, no nome do arquivo ("antes-V10")
	 * @return o arquivo criado
	 */
	static Path create(DataSource dataSource, Path dir, String label, LocalDateTime now) {
		Path target = dir.resolve(PREFIX + STAMP.format(now) + "-" + label + ".db");
		try {
			Files.createDirectories(dir);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Nao foi possivel criar a pasta de backups: " + dir, e);
		}
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			statement.execute("VACUUM INTO '" + target.toString().replace("'", "''") + "'");
		}
		catch (SQLException e) {
			throw new IllegalStateException("Nao foi possivel fazer o backup do banco em " + target, e);
		}
		return target;
	}

	/** Apaga os backups mais antigos, deixando os {@code keep} mais recentes. */
	static List<Path> keepNewest(Path dir, int keep) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			// o nome comeca com o horario, entao a ordem do nome e a ordem do tempo
			List<Path> backups = files
				.filter(p -> p.getFileName().toString().startsWith(PREFIX) && p.getFileName().toString().endsWith(".db"))
				.sorted()
				.toList();
			List<Path> old = backups.subList(0, Math.max(0, backups.size() - keep));
			for (Path p : old) {
				Files.deleteIfExists(p);
			}
			return old;
		}
		catch (IOException e) {
			throw new UncheckedIOException("Nao foi possivel limpar os backups antigos em " + dir, e);
		}
	}
}
