package dev.financas.boot.infra.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import dev.financas.boot.infra.demo.DemoDatabaseGuard;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * DataSource SQLite (arquivo local, sem servidor de banco): {@code journal_mode=WAL},
 * {@code busy_timeout} de 5 s, {@code getGeneratedKeys} para o Spring Data JDBC receber a chave
 * gerada e {@code foreign_keys} ligado, porque o SQLite vem com as chaves estrangeiras desligadas.
 */
@Configuration
@EnableConfigurationProperties(CofreDataProperties.class)
public class DataSourceConfig {

	private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);

	@Bean
	public DataSource dataSource(CofreDataProperties properties, Environment environment) {
		Path dbPath = properties.resolveDbPath();
		if (environment.acceptsProfiles(Profiles.of("demo"))) {
			DemoDatabaseGuard.check(dbPath, environment);
		}
		try {
			Files.createDirectories(dbPath.getParent());
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não foi possível criar a pasta de dados: " + dbPath.getParent(), e);
		}

		SQLiteConfig sqliteConfig = new SQLiteConfig();
		sqliteConfig.setJournalMode(SQLiteConfig.JournalMode.WAL);
		sqliteConfig.setBusyTimeout(5000);
		// BEGIN IMMEDIATE: a transação que lê e depois grava espera o lock em vez de falhar na hora com SQLITE_BUSY quando
		// outra conexão (o trabalhador em segundo plano, ADR-0043) gravou no meio dela
		sqliteConfig.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
		sqliteConfig.setGetGeneratedKeys(true);
		sqliteConfig.enforceForeignKeys(true);

		// as funções do Java que o SQL da lista de Favorecidos usa (ADR-0055, item 3), em cada conexão
		SQLiteDataSource dataSource = SqliteFunctions.dataSource(sqliteConfig);
		dataSource.setUrl("jdbc:sqlite:" + dbPath);

		log.info("Banco SQLite: {}", dbPath);
		return dataSource;
	}
}
