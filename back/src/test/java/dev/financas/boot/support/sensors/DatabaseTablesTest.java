package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteDataSource;

import dev.financas.boot.support.TemplateDatabase;

/**
 * A classificação das tabelas do sensor do plano (ADR-0052, Consequências): toda tabela do banco-modelo está em
 * exatamente uma das listas de {@link DatabaseTables}. Este teste reprova sempre, em qualquer modo: é a integridade do
 * sensor, e a tabela nova sem classificação o deixaria cego.
 */
class DatabaseTablesTest {

	@Test
	void everyTableOfTheTemplateIsGrowingOrCatalog(@TempDir Path folder) {
		SQLiteDataSource raw = new SQLiteDataSource();
		raw.setUrl("jdbc:sqlite:" + TemplateDatabase.copyTo(folder));
		Set<String> tables = new HashSet<>(JdbcClient.create(raw)
			.sql("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' "
					+ "AND name <> 'flyway_schema_history'")
			.query(String.class)
			.list());

		assertThat(DatabaseTables.GROWING.keySet()).as("tabelas nas duas listas")
			.doesNotContainAnyElementsOf(DatabaseTables.CATALOG.keySet());
		Set<String> classified = new HashSet<>(DatabaseTables.GROWING.keySet());
		classified.addAll(DatabaseTables.CATALOG.keySet());
		assertThat(tables).as("tabelas do banco sem classificação: ponha cada uma em DatabaseTables.GROWING (cresce com "
				+ "o histórico) ou em DatabaseTables.CATALOG (cadastro), com o motivo")
			.isSubsetOf(classified);
		assertThat(classified).as("tabelas classificadas que o banco não tem mais: tire de DatabaseTables")
			.isSubsetOf(tables);
	}

}
