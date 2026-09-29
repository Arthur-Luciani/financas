package dev.financas.infra.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * DataSource SQLite (arquivo local, sem servidor de banco). Mesma configuracao validada no
 * drum-coach: {@code journal_mode=WAL}, {@code busy_timeout} de 5s e
 * {@code getGeneratedKeys} habilitado para o Spring Data JDBC receber a PK gerada.
 * {@code foreign_keys} ligado porque o SQLite vem com FKs desativadas por padrao.
 */
@Configuration
@EnableConfigurationProperties(FinancasDataProperties.class)
public class DataSourceConfig {

	private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);

	@Bean
	public DataSource dataSource(FinancasDataProperties properties) {
		Path dbPath = properties.resolveDbPath();
		try {
			Files.createDirectories(dbPath.getParent());
		}
		catch (IOException e) {
			throw new UncheckedIOException("Nao foi possivel criar o diretorio de dados: " + dbPath.getParent(), e);
		}

		SQLiteConfig sqliteConfig = new SQLiteConfig();
		sqliteConfig.setJournalMode(SQLiteConfig.JournalMode.WAL);
		sqliteConfig.setBusyTimeout(5000);
		sqliteConfig.setGetGeneratedKeys(true);
		sqliteConfig.enforceForeignKeys(true);

		SQLiteDataSource dataSource = new SQLiteDataSource(sqliteConfig);
		dataSource.setUrl("jdbc:sqlite:" + dbPath);

		log.info("SQLite database file: {}", dbPath);
		return dataSource;
	}
}
