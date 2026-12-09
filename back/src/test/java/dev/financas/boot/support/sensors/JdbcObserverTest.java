package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import java.nio.file.Path;
import java.sql.Types;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteDataSource;

/** O observador JDBC (ADR-0052, item 2): conta comandos e linhas lidas só dentro de uma unidade de trabalho. */
class JdbcObserverTest {

	private JdbcClient jdbc;

	@BeforeEach
	void aTestDatabase(@TempDir Path folder) {
		SQLiteDataSource raw = new SQLiteDataSource();
		raw.setUrl("jdbc:sqlite:" + folder.resolve("observado.db"));
		DataSource observed = JdbcObserver.wrap(raw, new QueryPlanSensor());
		jdbc = JdbcClient.create(observed);
		jdbc.sql("CREATE TABLE item (id INTEGER PRIMARY KEY, name TEXT NOT NULL)").update();
		jdbc.sql("INSERT INTO item (name) VALUES ('a'), ('b'), ('c')").update();
	}

	@Test
	void countsCommandsAndRowsReadInsideTheUnit() {
		WorkUnit unit = WorkUnit.open("fixture");
		try {
			assertThat(jdbc.sql("SELECT name FROM item ORDER BY id").query(String.class).list()).hasSize(3);
			jdbc.sql("SELECT name FROM item WHERE id = ?").param(2).query(String.class).single();
			jdbc.sql("UPDATE item SET name = ? WHERE id = ?").params("d", 3).update();
		}
		finally {
			unit.close();
		}

		assertThat(unit.executions()).extracting(WorkUnit.Execution::sql)
			.containsExactly("SELECT name FROM item ORDER BY id", "SELECT name FROM item WHERE id = ?",
					"UPDATE item SET name = ? WHERE id = ?");
		assertThat(unit.executions()).extracting(WorkUnit.Execution::parameters)
			.containsExactly(List.of(), List.of(2), List.of("d", 3));
		assertThat(unit.rowsRead()).isEqualTo(4);
	}

	@Test
	void aNullParameterIsRecordedAsNull() {
		WorkUnit unit = WorkUnit.open("fixture");
		try {
			jdbc.sql("SELECT count(*) FROM item WHERE name IS ?").param(1, null, Types.VARCHAR)
				.query(Long.class)
				.single();
		}
		finally {
			unit.close();
		}

		assertThat(unit.executions()).singleElement()
			.extracting(WorkUnit.Execution::parameters)
			.asInstanceOf(LIST)
			.containsExactly((Object) null);
	}

	@Test
	void nothingOutsideAUnitIsRecorded() {
		jdbc.sql("SELECT name FROM item").query(String.class).list();
		WorkUnit unit = WorkUnit.open("fixture");
		unit.close();
		jdbc.sql("SELECT name FROM item WHERE id = 1").query(String.class).single();

		assertThat(unit.executions()).isEmpty();
		assertThat(unit.rowsRead()).isZero();
		assertThat(WorkUnit.current()).isNull();
	}

}
