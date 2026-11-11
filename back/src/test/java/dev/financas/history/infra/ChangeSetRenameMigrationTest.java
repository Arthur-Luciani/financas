package dev.financas.history.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.StringTokenizer;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A V21 (#513, ADR-0050) renomeia a tabela do histórico para {@code change_set} num banco que já
 * tem dados: o conteúdo e os vínculos sobrevivem, e o histórico continua só de inclusão (os gatilhos são recriados
 * com os nomes novos).
 */
class ChangeSetRenameMigrationTest {

	@TempDir
	Path dir;

	@Test
	void theHistoryKeepsItsContentAndStaysAppendOnlyAfterTheRename() throws Exception {
		String url = "jdbc:sqlite:" + dir.resolve("cofre.db");
		Flyway.configure().dataSource(url, null, null).locations("classpath:db/cofre").target("20").load().migrate();

		try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
			StringTokenizer statements = new StringTokenizer(seed(), ";");
			while (statements.hasMoreTokens()) {
				String sql = statements.nextToken();
				if (!sql.isBlank()) {
					s.executeUpdate(sql);
				}
			}
		}

		Flyway.configure().dataSource(url, null, null).locations("classpath:db/cofre").load().migrate();

		try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
			assertThat(rows(s, "SELECT id, cause, summary, undoes_change_set_id FROM change_set ORDER BY id"))
				.containsExactly("1|TRANSACTION|a|null", "2|UNDO|Desfazer: a|1");
			assertThat(rows(s, "SELECT change_set_id, aggregate_type, aggregate_id, after FROM aggregate_change"))
				.containsExactly("1|T|7|{\"v\":1}");
			for (String sql : List.of("UPDATE change_set SET summary = 'x'", "DELETE FROM change_set",
					"UPDATE aggregate_change SET after = 'x'", "DELETE FROM aggregate_change")) {
				assertThatThrownBy(() -> s.execute(sql)).as(sql)
					.isInstanceOf(SQLException.class)
					.hasMessageContaining("O histórico é só de inclusão");
			}
		}
	}

	private static String seed() throws IOException {
		try (InputStream in = ChangeSetRenameMigrationTest.class.getResourceAsStream("/db/historico-antes-da-v21.sql")) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
		}
	}

	private static List<String> rows(Statement s, String sql) throws SQLException {
		List<String> rows = new ArrayList<>();
		try (ResultSet rs = s.executeQuery(sql)) {
			int n = rs.getMetaData().getColumnCount();
			while (rs.next()) {
				List<String> cols = new ArrayList<>();
				for (int i = 1; i <= n; i++) {
					cols.add(String.valueOf(rs.getObject(i)));
				}
				rows.add(String.join("|", cols));
			}
		}
		return rows;
	}
}
