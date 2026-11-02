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
 * A V16 (#422, ADR-0044): sai o que só servia aos tradutores. Os "achou" e o {@code named_at} ficam, os "nada" e
 * "ambíguo" somem para o modelo buscar de novo, e a tabela {@code order_email} deixa de existir.
 */
class OrderSearchCleanupMigrationTest {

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
		flyway("15").migrate();
	}

	private Flyway flyway(String target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/cofre").target(target).load();
	}

	private long transaction() {
		jdbc.sql("INSERT INTO ledger_transaction (date) VALUES ('2026-09-30')").update();
		return jdbc.sql("SELECT max(id) FROM ledger_transaction").query(Long.class).single();
	}

	private List<Map<String, Object>> rows(String sql) {
		return jdbc.sql(sql).query().listOfRows();
	}

	@Test
	void foundStaysAndNothingAndAmbiguousGo() {
		long found = transaction();
		long nothing = transaction();
		long ambiguous = transaction();
		jdbc.sql("""
				INSERT INTO order_search (transaction_id, result, store, order_number, order_date, total, installment, items,
					translator, message_id, searched_at, named_at, layout)
				VALUES (:t, 'FOUND', 'Loja', '123', '2026-09-30', '42.90', NULL, '["Fone"]', 'mercado-livre', '<a@x>',
					'2026-10-01T10:00:00Z', '2026-10-01T11:00:00Z', 'abc')""").param("t", found).update();
		jdbc.sql("INSERT INTO order_search (transaction_id, result, searched_at) VALUES (:t, 'NOTHING', '2026-10-01T10:00:00Z')")
			.param("t", nothing)
			.update();
		jdbc.sql("INSERT INTO order_search (transaction_id, result, searched_at) VALUES (:t, 'AMBIGUOUS', '2026-10-01T10:00:00Z')")
			.param("t", ambiguous)
			.update();
		jdbc.sql("INSERT INTO order_email (message_id, store, signature, was_read, seen_at) VALUES ('<a@x>', 'Loja', 's', 1, 'x')")
			.update();

		flyway("16").migrate();

		assertThat(rows("SELECT transaction_id, result, order_date, items, reader, message_id, named_at FROM order_search"))
			.containsExactly(Map.of("transaction_id", (int) found, "result", "FOUND", "order_date", "2026-09-30", "items",
					"[\"Fone\"]", "reader", "mercado-livre", "message_id", "<a@x>", "named_at", "2026-10-01T11:00:00Z"));
		assertThat(rows("PRAGMA table_info(order_search)")).extracting(row -> row.get("name"))
			.containsExactly("transaction_id", "result", "order_date", "items", "reader", "message_id", "searched_at",
					"named_at");
		assertThat(rows("SELECT name FROM sqlite_master WHERE name = 'order_email'")).isEmpty();
		assertThat(rows("PRAGMA foreign_key_check")).isEmpty();
	}
}
