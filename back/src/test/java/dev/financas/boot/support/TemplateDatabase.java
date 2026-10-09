package dev.financas.boot.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.flywaydb.core.Flyway;

/**
 * Banco-modelo dos testes (ADR-0015, item 3): migrado uma vez por execução com as migrações de
 * {@code db/cofre}, num arquivo temporário. Cada teste de integração recebe uma cópia, para não
 * pagar o Flyway a cada teste e para nenhum teste enxergar o que outro gravou.
 */
public final class TemplateDatabase {

	private static final Path TEMPLATE = migrate();

	private TemplateDatabase() {
	}

	/** Copia o banco-modelo para {@code dir/cofre.db} e devolve o caminho da cópia. */
	public static Path copyTo(Path dir) {
		Path copy = dir.resolve("cofre.db");
		try {
			Files.createDirectories(dir);
			Files.copy(TEMPLATE, copy);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não foi possível copiar o banco-modelo para " + copy, e);
		}
		return copy;
	}

	private static Path migrate() {
		try {
			Path dir = Files.createTempDirectory("cofre-modelo-");
			Path db = dir.resolve("cofre.db");
			// sem WAL (o padrão do driver): ao fechar, tudo está no arquivo, e a cópia é completa
			Flyway.configure().dataSource("jdbc:sqlite:" + db, null, null).locations("classpath:db/cofre").load().migrate();
			// o JVM apaga na ordem inversa do registro: o arquivo antes da pasta
			dir.toFile().deleteOnExit();
			db.toFile().deleteOnExit();
			return db;
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não foi possível criar o banco-modelo", e);
		}
	}
}
