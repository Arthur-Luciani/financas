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
 * O sensor de comando repetido prova que detecta (ADR-0052, item 3), sempre no modo falha: a releitura e o N+1 numa
 * unidade de fixture reprovam, e duas leituras diferentes não; a gravação da tabela lida recomeça a contagem (#565), e o
 * N+1 só conta entre leituras que saem do mesmo ponto do código (#565, etapa 7).
 */
class RepeatedStatementSensorTest {

	private JdbcClient jdbc;

	@BeforeEach
	void aTestDatabase(@TempDir Path folder) {
		SQLiteDataSource raw = new SQLiteDataSource();
		raw.setUrl("jdbc:sqlite:" + folder.resolve("repetido.db"));
		jdbc = JdbcClient.create(JdbcObserver.wrap(raw, new QueryPlanSensor()));
		jdbc.sql("CREATE TABLE item (id INTEGER PRIMARY KEY, name TEXT NOT NULL)").update();
		jdbc.sql("INSERT INTO item (name) VALUES ('a'), ('b')").update();
	}

	@Test
	void theSameReadWithTheSameParametersIsAReread() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("SELECT  name\n FROM item WHERE id = ?").param(1).query(String.class).single();
		});

		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("[Comando repetido] fixture")
			.hasMessageContaining("releitura: `SELECT name FROM item WHERE id = ?` 2 vezes")
			.hasMessageContaining(RepeatedStatementSensor.REREAD_FIX);
	}

	@Test
	void theSameReadWithOtherParametersIsAnNPlusOne() {
		List<Finding> findings = findingsOf(db -> {
			for (int id = 1; id <= 2; id++) {
				db.sql("SELECT name FROM item WHERE id = ?").param(id).query(String.class).single();
			}
		});

		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("N+1: `SELECT name FROM item WHERE id = ?` 2 vezes")
			.hasMessageContaining(RepeatedStatementSensor.N_PLUS_ONE_FIX);
	}

	@Test
	void inListsOfOtherSizesAreTheSameCommand() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id IN (:ids)").param("ids", List.of(1)).query(String.class).list();
			db.sql("SELECT name FROM item WHERE id IN (:ids)").param("ids", List.of(1, 2)).query(String.class).list();
		});

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("N+1: `SELECT name FROM item WHERE id IN (?…)` 2 vezes");
	}

	@Test
	void twoDifferentReadsAndRepeatedWritesAreNotFindings() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("SELECT id FROM item WHERE name = ?").param("b").query(Long.class).single();
			db.sql("UPDATE item SET name = ? WHERE id = ?").params("c", 1).update();
			db.sql("UPDATE item SET name = ? WHERE id = ?").params("d", 2).update();
		});

		assertThat(findings).isEmpty();
		assertThatCode(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).doesNotThrowAnyException();
	}

	@Test
	void aWriteToTheReadTableStartsTheCountAgain() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("UPDATE item SET name = ? WHERE id = ?").params("c", 1).update();
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
		});

		assertThat(findings).isEmpty();
	}

	@Test
	void aWriteToAnotherTableDoesNotStartTheCountAgain() {
		jdbc.sql("CREATE TABLE other (id INTEGER PRIMARY KEY)").update();
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("INSERT INTO other (id) VALUES (?)").param(1).update();
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
		});

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("releitura: `SELECT name FROM item WHERE id = ?` 2 vezes");
	}

	@Test
	void aRepetitionBetweenTwoWritesIsStillAFinding() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("DELETE FROM item WHERE id = ?").param(3).update();
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("SELECT name FROM item WHERE id = ?").param(2).query(String.class).single();
		});

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("N+1: `SELECT name FROM item WHERE id = ?` 2 vezes");
	}

	@Test
	void twoRereadsOfOtherParametersInSeparateSegmentsAreStillRereads() {
		List<Finding> findings = findingsOf(db -> {
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("SELECT name FROM item WHERE id = ?").param(1).query(String.class).single();
			db.sql("UPDATE item SET name = ? WHERE id = ?").params("c", 1).update();
			db.sql("SELECT name FROM item WHERE id = ?").param(2).query(String.class).single();
			db.sql("SELECT name FROM item WHERE id = ?").param(2).query(String.class).single();
		});

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("releitura: `SELECT name FROM item WHERE id = ?` 4 vezes");
	}

	@Test
	void otherParametersFromAnotherPointOfTheCodeAreNotAnNPlusOne() {
		List<Finding> findings = findingsOf(
				execution("SELECT name FROM item WHERE id = ?", 1, "Repository.load:5", "UseCase.run:10"),
				execution("SELECT name FROM item WHERE id = ?", 2, "Repository.load:5", "Classifier.build:20"));

		assertThat(findings).isEmpty();
	}

	@Test
	void otherParametersFromTheSamePointOfTheCodeAreAnNPlusOne() {
		List<Finding> findings = findingsOf(
				execution("SELECT name FROM item WHERE id = ?", 1, "Repository.load:5", "UseCase.run:10"),
				execution("SELECT name FROM item WHERE id = ?", 9, "Repository.load:5", "Classifier.build:20"),
				execution("SELECT name FROM item WHERE id = ?", 2, "Repository.load:5", "UseCase.run:10"));

		assertThat(findings).singleElement()
			.satisfies(finding -> assertThat(finding.what())
				.isEqualTo("N+1: `SELECT name FROM item WHERE id = ?` 2 vezes"))
			.satisfies(finding -> assertThat(finding.where()).isEqualTo("fixture, Repository.load:5"));
	}

	@Test
	void theSameParametersFromAnotherPointOfTheCodeAreStillAReread() {
		List<Finding> findings = findingsOf(
				execution("SELECT name FROM item WHERE id = ?", 1, "Repository.load:5", "UseCase.run:10"),
				execution("SELECT name FROM item WHERE id = ?", 1, "Repository.load:5", "Classifier.build:20"));

		assertThat(findings).singleElement()
			.extracting(Finding::what)
			.isEqualTo("releitura: `SELECT name FROM item WHERE id = ?` 2 vezes");
	}

	/** Uma execução com a pilha do código do Cofre, de dentro para fora: o primeiro é o site. */
	private static WorkUnit.Execution execution(String sql, Object parameter, String... stack) {
		return new WorkUnit.Execution(sql, List.of(parameter), stack[0], List.of(stack));
	}

	private static List<Finding> findingsOf(WorkUnit.Execution... executions) {
		WorkUnit unit = WorkUnit.open("fixture");
		try {
			for (WorkUnit.Execution execution : executions) {
				unit.executed(execution);
			}
		}
		finally {
			unit.close();
		}
		return RepeatedStatementSensor.findings(unit);
	}

	private List<Finding> findingsOf(Consumer<JdbcClient> work) {
		WorkUnit unit = WorkUnit.open("fixture");
		try {
			work.accept(jdbc);
		}
		finally {
			unit.close();
		}
		return RepeatedStatementSensor.findings(unit);
	}

}
