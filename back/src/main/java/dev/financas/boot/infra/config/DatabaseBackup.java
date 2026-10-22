package dev.financas.boot.infra.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

import javax.sql.DataSource;

/**
 * Cópia do arquivo SQLite para a pasta de backups, mantendo só as mais recentes. Usa
 * {@code VACUUM INTO}, que grava uma cópia consistente mesmo com conexões abertas (copiar o
 * arquivo direto pode pegar o WAL pela metade).
 *
 * O horário no nome é em UTC ({@code cofre-20261009-173000-000Z-antes-V2.db}): sem horário de
 * verão nem mudança de fuso, a ordem do nome é sempre a ordem do tempo, e a limpeza confia nela.
 *
 * A pasta é a mesma do app antigo ({@code ~/.financas/backups}); o prefixo {@value #PREFIX} separa
 * as cópias de cada um, e a limpeza só olha as deste app.
 */
public final class DatabaseBackup {

	static final String PREFIX = "cofre-";

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS'Z'")
		.withZone(ZoneOffset.UTC);

	private DatabaseBackup() {
	}

	/**
	 * Grava uma cópia do banco antes de uma mudança.
	 *
	 * @param label o motivo, no nome do arquivo ("antes-V2")
	 * @return o arquivo criado
	 */
	public static Path create(DataSource dataSource, Path dir, String label, Instant now) {
		Path target = dir.resolve(PREFIX + STAMP.format(now) + "-" + label + ".db");
		try {
			Files.createDirectories(dir);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não foi possível criar a pasta de backups: " + dir, e);
		}
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			statement.execute("VACUUM INTO '" + target.toString().replace("'", "''") + "'");
		}
		catch (SQLException e) {
			throw new IllegalStateException("Não foi possível fazer o backup do banco em " + target, e);
		}
		return target;
	}

	/** Apaga os backups mais antigos deste app, deixando os {@code keep} mais recentes. */
	static List<Path> keepNewest(Path dir, int keep) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			// o nome começa com o horário, então a ordem do nome é a ordem do tempo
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
			throw new UncheckedIOException("Não foi possível limpar os backups antigos em " + dir, e);
		}
	}
}
