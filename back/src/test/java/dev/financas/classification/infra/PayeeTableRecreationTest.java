package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * A V10 (#294): a tabela {@code payee} é recriada sem {@code default_account_id} e {@code self}. Com
 * {@code foreign_keys} ligado, apagar a velha apagaria os identificadores em cascata; o teste confere que os
 * identificadores, as regras e as datas do favorecido são os mesmos antes e depois.
 */
class PayeeTableRecreationTest {

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private SQLiteDataSource dataSource;

	@BeforeEach
	void setUp() {
		SQLiteConfig config = new SQLiteConfig();
		config.enforceForeignKeys(true);
		dataSource = new SQLiteDataSource(config);
		dataSource.setUrl("jdbc:sqlite:" + dir.resolve("cofre.db"));
		jdbc = JdbcClient.create(dataSource);
		flyway("9").migrate();
	}

	private Flyway flyway(String target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/cofre").target(target).load();
	}

	private long payee(String nickname, String created, String updated, String... names) {
		jdbc.sql("INSERT INTO payee (nickname, created_at, updated_at) VALUES (:n, :c, :u)")
			.param("n", nickname)
			.param("c", created)
			.param("u", updated)
			.update();
		long id = jdbc.sql("SELECT id FROM payee WHERE nickname = :n").param("n", nickname).query(Long.class).single();
		for (String name : names) {
			jdbc.sql("INSERT INTO payee_identifier (kind, value, payee_id) VALUES ('NAME', :v, :p)")
				.param("v", name)
				.param("p", id)
				.update();
		}
		return id;
	}

	private List<Map<String, Object>> rows(String sql) {
		return jdbc.sql(sql).query().listOfRows();
	}

	@Test
	void identifiersRulesAndDatesSurviveTheRecreation() {
		jdbc.sql("INSERT INTO account (name, klass, type, position) VALUES ('Mercado', 'EXPENSE', 'CATEGORY', 0)").update();
		long account = jdbc.sql("SELECT id FROM account WHERE name = 'Mercado'").query(Long.class).single();
		long beltrano = payee("Beltrano", "2026-10-01T10:00:00Z", "2026-10-05T10:00:00Z", "BELTRANO", "BELTRANO LTDA");
		long fulano = payee("Fulano", null, null, "FULANO");
		jdbc.sql("UPDATE payee SET default_account_id = :a, self = 1 WHERE id = :p").param("a", account).param("p", beltrano).update();
		jdbc.sql("INSERT INTO rule (priority, payee_id, counter_account_id) VALUES (1, :p, :a)")
			.param("p", beltrano)
			.param("a", account)
			.update();
		jdbc.sql("INSERT INTO rule (priority, payee_id, title) VALUES (2, :p, 'Compras')").param("p", fulano).update();
		String payees = "SELECT id, nickname, created_at, updated_at FROM payee ORDER BY id";
		String identifiers = "SELECT kind, value, payee_id FROM payee_identifier ORDER BY kind, value";
		String rules = "SELECT id, priority, payee_id, counter_account_id, title FROM rule ORDER BY id";
		var payeesBefore = rows(payees);
		var identifiersBefore = rows(identifiers);
		var rulesBefore = rows(rules);
		assertThat(identifiersBefore).hasSize(3);

		flyway("10").migrate();

		assertThat(rows(payees)).isEqualTo(payeesBefore);
		assertThat(rows(identifiers)).isEqualTo(identifiersBefore);
		assertThat(rows(rules)).isEqualTo(rulesBefore);
		assertThat(rows("PRAGMA table_info(payee)")).extracting(row -> row.get("name"))
			.containsExactly("id", "nickname", "created_at", "updated_at");
		assertThat(rows("PRAGMA foreign_key_check")).isEmpty();
		assertThat(jdbc.sql("PRAGMA foreign_keys").query(Long.class).single()).isEqualTo(1L);
	}

	@Test
	void theForeignKeysStillPointToThePayeeAndStillCascade() {
		long id = payee("Beltrano", null, null, "BELTRANO");
		jdbc.sql("INSERT INTO rule (priority, payee_id, title) VALUES (1, :p, 'x')").param("p", id).update();

		flyway("10").migrate();

		assertThat(rows("PRAGMA foreign_key_list(payee_identifier)")).extracting(row -> row.get("table"))
			.containsExactly("payee");
		assertThat(rows("PRAGMA foreign_key_list(rule)")).extracting(row -> row.get("table")).contains("payee");
		// o ON DELETE CASCADE dos identificadores continua valendo
		jdbc.sql("DELETE FROM rule WHERE payee_id = :p").param("p", id).update();
		jdbc.sql("DELETE FROM payee WHERE id = :p").param("p", id).update();
		assertThat(rows("SELECT * FROM payee_identifier")).isEmpty();
	}

	@Test
	void aNewDatabaseGetsTheTableWithoutTheColumns() {
		flyway("10").migrate();

		assertThat(rows("PRAGMA table_info(payee)")).extracting(row -> row.get("name"))
			.containsExactly("id", "nickname", "created_at", "updated_at");
	}
}
