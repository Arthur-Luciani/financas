package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** O texto do SQL para os sensores: a forma normalizada e o que conta como leitura. */
class SqlTest {

	@Test
	void spacesAndInListsAreNormalized() {
		assertThat(Sql.normalize("  SELECT a\n\tFROM t WHERE id in (?, ?,?) ")).isEqualTo("SELECT a FROM t WHERE id IN (?…)");
	}

	@Test
	void readsAreSelectAndWithThatDoNotWrite() {
		assertThat(Sql.isRead("SELECT 1")).isTrue();
		assertThat(Sql.isRead("/* conta */ select 1")).isTrue();
		assertThat(Sql.isRead("-- conta\nSELECT 1")).isTrue();
		assertThat(Sql.isRead("(SELECT 1) UNION (SELECT 2)")).isTrue();
		assertThat(Sql.isRead("WITH x AS (SELECT 1) SELECT * FROM x")).isTrue();
		assertThat(Sql.isRead("WITH x AS (SELECT 1) UPDATE t SET a = 1")).isFalse();
		assertThat(Sql.isRead("INSERT INTO t SELECT 1")).isFalse();
		assertThat(Sql.isRead("UPDATE t SET a = 1")).isFalse();
	}

	@Test
	void plannedCommandsAreTheOnesThatReadATable() {
		assertThat(Sql.isPlanned("SELECT 1")).isTrue();
		assertThat(Sql.isPlanned("-- conta\nwith x AS (SELECT 1) UPDATE t SET a = 1")).isTrue();
		assertThat(Sql.isPlanned("UPDATE t SET a = 1 WHERE id = ?")).isTrue();
		assertThat(Sql.isPlanned("DELETE FROM t")).isTrue();
		assertThat(Sql.isPlanned("INSERT INTO t (a) SELECT a FROM u")).isTrue();
		assertThat(Sql.isPlanned("INSERT INTO t (a) VALUES (?)")).isFalse();
		assertThat(Sql.isPlanned("CREATE TABLE t (a)")).isFalse();
		assertThat(Sql.isPlanned("PRAGMA foreign_keys")).isFalse();
	}

	@Test
	void theWrittenTableIsTheOneAfterTheWriteKeyword() {
		assertThat(Sql.writtenTable("INSERT INTO entry (a) VALUES (?)")).contains("entry");
		assertThat(Sql.writtenTable("insert or replace into \"Review_Mark\" (a) values (?)")).contains("review_mark");
		assertThat(Sql.writtenTable("UPDATE ledger_transaction SET a = 1")).contains("ledger_transaction");
		assertThat(Sql.writtenTable("-- apaga\nDELETE FROM entry WHERE id = ?")).contains("entry");
		assertThat(Sql.writtenTable("WITH x AS (SELECT id FROM u WHERE (a)) UPDATE t SET a = 1")).contains("t");
		assertThat(Sql.writtenTable("SELECT a FROM t")).isEmpty();
		assertThat(Sql.writtenTable("PRAGMA foreign_keys")).isEmpty();
	}

	@Test
	void theReadTablesAreTheOnesAfterFromAndJoin() {
		assertThat(Sql.readTables("SELECT e.a FROM entry e JOIN ledger_transaction t ON t.id = e.tx"
				+ " WHERE EXISTS (SELECT 1 FROM Review_Mark r WHERE r.tx = t.id)"))
			.containsExactly("entry", "ledger_transaction", "review_mark");
	}

}
