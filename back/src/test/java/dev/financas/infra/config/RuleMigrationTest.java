package dev.financas.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

/**
 * A V14 (ADR-0012) leva as regras de favorecido para a tabela {@code rule}, com o favorecido
 * como condicao e a ordem de cada favorecido preservada, e troca o recorrente ignorado pelo
 * nome da regra ({@code payee:3:FUTEBOL}) por {@code rule:{id}}. A {@code payee_rule} fica.
 */
class RuleMigrationTest {

	@TempDir
	Path tempDir;

	@Test
	void payeeRulesBecomeRulesWithThePayeeAsCondition() throws Exception {
		String url = "jdbc:sqlite:" + tempDir.resolve("financas.db");
		Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target("13").load().migrate();

		SQLiteDataSource dataSource = new SQLiteDataSource();
		dataSource.setUrl(url);
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			s.execute("""
					INSERT INTO payee (id, nickname, is_self, created_at, updated_at)
					VALUES (3, 'Beltrano', 0, 't', 't'), (4, 'Eu', 0, 't', 't')""");
			s.execute("""
					INSERT INTO payee_rule (payee_id, position, direction, amount_min, amount_max, description,
					    title, category_id, created_at, updated_at)
					VALUES (3, 1, 'OUT', '120', '120', NULL, 'Churrasco', NULL, 't', 't'),
					       (3, 0, 'OUT', '55', '55', NULL, 'Futebol', 6, 't', 't'),
					       (4, 0, NULL, NULL, NULL, 'Ted Conta Salario', 'Salário', NULL, 't', 't')""");
			s.execute("INSERT INTO recurring_ignored (group_key, created_at) VALUES ('payee:3:FUTEBOL', 't')");
		}

		Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target("14").load().migrate();

		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			List<String> rules = new ArrayList<>();
			try (ResultSet rs = s.executeQuery("""
					SELECT id, payee_id, title, category_id, description_op, description_text, direction, amount_min,
					    enabled, extraordinary
					FROM rule ORDER BY priority""")) {
				while (rs.next()) {
					rules.add(rs.getLong("payee_id") + " " + rs.getString("title") + " " + rs.getString("category_id")
							+ " " + rs.getString("description_op") + " " + rs.getString("description_text") + " "
							+ rs.getString("direction") + " " + rs.getString("amount_min") + " " + rs.getInt("enabled")
							+ rs.getInt("extraordinary"));
				}
			}
			assertThat(rules).containsExactly("3 Futebol 6 null null OUT 55 10", "3 Churrasco null null null OUT 120 10",
					"4 Salário null IS TED CONTA SALARIO null null 10");
			assertThat(single(s, "SELECT group_key FROM recurring_ignored"))
				.isEqualTo("rule:" + single(s, "SELECT id FROM rule WHERE title = 'Futebol'"));
			assertThat(single(s, "SELECT count(*) FROM payee_rule")).isEqualTo("3");
		}
	}

	private static String single(Statement s, String sql) throws SQLException {
		try (ResultSet rs = s.executeQuery(sql)) {
			rs.next();
			return rs.getString(1);
		}
	}
}
