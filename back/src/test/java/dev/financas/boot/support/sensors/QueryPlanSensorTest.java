package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteDataSource;

/**
 * O sensor do plano prova que detecta (ADR-0052, item 3), sempre no modo falha: a consulta sem filtro numa tabela que
 * cresce com o histórico dá achado, e a mesma consulta pela chave ou por coluna com índice não dá. É também o teste do
 * formato do {@code EXPLAIN QUERY PLAN}: se a versão do SQLite o mudar, ele reprova.
 */
class QueryPlanSensorTest {

	private JdbcClient jdbc;

	private QueryPlanSensor sensor;

	@BeforeEach
	void aTestDatabase(@TempDir Path folder) {
		SQLiteDataSource raw = new SQLiteDataSource();
		raw.setUrl("jdbc:sqlite:" + folder.resolve("plano.db"));
		sensor = new QueryPlanSensor();
		jdbc = JdbcClient.create(JdbcObserver.wrap(raw, sensor));
		jdbc.sql("CREATE TABLE entry (id INTEGER PRIMARY KEY, account_id INTEGER NOT NULL, memo TEXT)").update();
		jdbc.sql("CREATE INDEX entry_account ON entry (account_id)").update();
		jdbc.sql("CREATE TABLE account (id INTEGER PRIMARY KEY, name TEXT NOT NULL)").update();
		jdbc.sql("INSERT INTO account (name) VALUES ('a')").update();
		jdbc.sql("INSERT INTO entry (account_id, memo) VALUES (1, 'x'), (1, 'y')").update();
	}

	@Test
	void aReadWithoutFilterOnAGrowingTableIsAFinding() {
		List<Finding> findings = findingsOf(db -> db.sql("SELECT memo FROM entry").query(String.class).list());

		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("[Plano] fixture")
			.hasMessageContaining("`SCAN entry` em `SELECT memo FROM entry`")
			.hasMessageContaining(QueryPlanSensor.FIX);
	}

	@Test
	void aFilterWithoutIndexIsAFindingAndAnAliasDoesNotHideTheTable() {
		List<Finding> findings = findingsOf(
				db -> db.sql("SELECT e.id FROM entry AS e WHERE e.memo = ?").param("x").query(Long.class).list());

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("`SCAN e` (`entry`) em `SELECT e.id FROM entry AS e WHERE e.memo = ?`");
	}

	@Test
	void writesThatReadAreExplainedToo() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("UPDATE entry SET memo = ? WHERE memo = ?").params("z", "x").update();
			db.sql("DELETE FROM entry WHERE memo = ?").param("nada").update();
		});

		assertThat(findings).hasSize(2).allSatisfy(finding -> assertThat(finding.what()).startsWith("`SCAN entry`"));
	}

	@Test
	void theKeyAnIndexedColumnAndACatalogTableAreNotFindings() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT memo FROM entry WHERE id = ?").param(1).query(String.class).single();
			db.sql("SELECT memo FROM entry WHERE account_id = ?").param(1).query(String.class).list();
			db.sql("SELECT name FROM account").query(String.class).list();
			db.sql("INSERT INTO entry (account_id, memo) VALUES (?, ?)").params(1, "w").update();
		});

		assertThat(findings).isEmpty();
		assertThatCode(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).doesNotThrowAnyException();
	}

	@Test
	void outsideAUnitNothingIsExplained() {
		jdbc.sql("SELECT memo FROM entry").query(String.class).list();

		assertThat(findingsOf(db -> {
		})).isEmpty();
	}

	@Test
	void theSameCommandIsExplainedOnceAndSeenInEveryUnit() {
		List<Finding> first = findingsOf(db -> db.sql("SELECT memo FROM entry").query(String.class).list());
		jdbc.sql("DROP TABLE entry").update();
		jdbc.sql("CREATE TABLE entry (id INTEGER PRIMARY KEY, memo TEXT)").update();
		jdbc.sql("CREATE INDEX entry_memo ON entry (memo)").update();
		// o plano não roda de novo: o cache é por SQL normalizado, e o achado é o mesmo
		List<Finding> second = findingsOf(db -> db.sql("SELECT  memo\nFROM entry").query(String.class).list());

		assertThat(second).isEqualTo(first);
	}

	@Test
	void anAliasOfACatalogTableOrOfAColumnIsNotAGrowingTable() {
		assertThat(QueryPlanSensor.scans("SELECT a.name, e.memo AS e FROM account a JOIN entry AS e ON e.account_id = a.id",
				List.of("SCAN a", "SEARCH e USING INDEX entry_account (account_id=?)"))).isEmpty();
		assertThat(QueryPlanSensor.scans("SELECT x.id FROM account a,entry x", List.of("SCAN a", "SCAN x")))
			.containsExactly(new QueryPlanSensor.Scan("SCAN x", "x", List.of("entry")));
		assertThat(QueryPlanSensor.scans("UPDATE entry AS e SET memo = ? WHERE e.memo = ?", List.of("SCAN e")))
			.containsExactly(new QueryPlanSensor.Scan("SCAN e", "e", List.of("entry")));
	}

	@Test
	void anAliasThatTheSqlReusesNamesEveryTableItCanBe() {
		List<QueryPlanSensor.Scan> scans = QueryPlanSensor.scans(
				"SELECT e.id FROM entry e WHERE e.account_id IN (SELECT e.id FROM account e)",
				List.of("SEARCH e USING INDEX entry_account (account_id=?)", "SCAN e"));

		assertThat(scans).singleElement()
			.extracting(QueryPlanSensor.Scan::describe)
			.isEqualTo("`SCAN e` (`entry` ou `account`: o SQL repete o apelido)");
	}

	private List<Finding> findingsOf(Consumer<JdbcClient> work) {
		WorkUnit unit = WorkUnit.open("fixture");
		try {
			work.accept(jdbc);
		}
		finally {
			unit.close();
		}
		return sensor.findings(unit);
	}

}
