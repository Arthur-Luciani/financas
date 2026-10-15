package dev.financas.boot.infra.config;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * Confere um arquivo do banco sem subir o Cofre ({@code java -jar cofre.jar verificar-banco <arquivo>}):
 * o motor do instalador compara o original e a cópia antes de mover o original (ADR-0025, item 3).
 * Abre só para leitura e imprime, uma por linha, {@code integrity=ok} (ou {@code integrity=erro ...})
 * e {@code transactions=N}. Sai com 0 se íntegro, 1 se não.
 */
public final class DatabaseCheck {

	/** O primeiro argumento do jar que pede esta conferência no lugar de subir o Cofre. */
	public static final String COMMAND = "verificar-banco";

	private DatabaseCheck() {
	}

	public static int run(Path db, PrintStream out) {
		if (!Files.isRegularFile(db)) {
			out.println("integrity=erro arquivo não encontrado: " + db);
			return 1;
		}
		SQLiteConfig config = new SQLiteConfig();
		config.setReadOnly(true);
		SQLiteDataSource dataSource = new SQLiteDataSource(config);
		dataSource.setUrl("jdbc:sqlite:" + db.toAbsolutePath());
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			String integrity = single(statement, "PRAGMA integrity_check");
			if (!"ok".equals(integrity)) {
				out.println("integrity=erro " + integrity);
				return 1;
			}
			out.println("integrity=ok");
			out.println("transactions=" + single(statement, "SELECT COUNT(*) FROM ledger_transaction"));
			return 0;
		}
		catch (SQLException e) {
			out.println("integrity=erro " + e.getMessage());
			return 1;
		}
	}

	private static String single(Statement statement, String sql) throws SQLException {
		try (ResultSet rs = statement.executeQuery(sql)) {
			return rs.next() ? rs.getString(1) : null;
		}
	}
}
