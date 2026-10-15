package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * O {@code java -jar cofre.jar verificar-banco <arquivo>} que o motor do instalador usa para conferir
 * a cópia do banco (ADR-0025, item 3): íntegro e quantas transações, sem subir o Cofre nem mudar o
 * arquivo.
 */
class DatabaseCheckTest {

	@TempDir
	Path dir;

	@Test
	void anIntactDatabaseTellsHowManyTransactions() throws Exception {
		Path db = dir.resolve("cofre.db");
		SQLiteDataSource dataSource = new SQLiteDataSource();
		dataSource.setUrl("jdbc:sqlite:" + db);
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			s.execute("CREATE TABLE ledger_transaction (id INTEGER PRIMARY KEY)");
			s.execute("INSERT INTO ledger_transaction VALUES (1), (2), (3)");
		}
		byte[] before = Files.readAllBytes(db);

		Output output = run(db);

		assertThat(output.exit()).isZero();
		assertThat(output.text().lines()).containsExactly("integrity=ok", "transactions=3");
		assertThat(Files.readAllBytes(db)).isEqualTo(before);
	}

	@Test
	void aFileThatIsNotADatabaseFails() throws Exception {
		Path db = Files.writeString(dir.resolve("cofre.db"), "isto não é um banco");

		Output output = run(db);

		assertThat(output.exit()).isEqualTo(1);
		assertThat(output.text()).startsWith("integrity=erro");
	}

	@Test
	void aMissingFileFailsWithoutCreatingIt() {
		Path db = dir.resolve("nao-existe.db");

		Output output = run(db);

		assertThat(output.exit()).isEqualTo(1);
		assertThat(output.text()).startsWith("integrity=erro");
		assertThat(db).doesNotExist();
	}

	private static Output run(Path db) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int exit = DatabaseCheck.run(db, new PrintStream(bytes, true, StandardCharsets.UTF_8));
		return new Output(exit, bytes.toString(StandardCharsets.UTF_8));
	}

	private record Output(int exit, String text) {
	}
}
