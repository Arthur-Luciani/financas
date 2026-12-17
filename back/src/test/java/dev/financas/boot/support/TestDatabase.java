package dev.financas.boot.support;

import java.nio.file.Path;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import dev.financas.boot.infra.config.SqliteFunctions;
import dev.financas.boot.support.sensors.JdbcObserver;

import tools.jackson.databind.json.JsonMapper;

/**
 * Base leve dos testes de persistência: uma cópia do {@link TemplateDatabase banco-modelo} e um
 * {@link JdbcClient} sobre ela, sem subir o Spring. Chaves estrangeiras ligadas, como no app.
 */
public final class TestDatabase {

	public static final JsonMapper JSON = JsonMapper.builder().build();

	private TestDatabase() {
	}

	/** Copia o banco-modelo para {@code dir} e devolve um cliente sobre a cópia. */
	public static JdbcClient copyIn(Path dir) {
		return JdbcClient.create(dataSourceIn(dir));
	}

	/**
	 * Como {@link #copyIn}, com o observador dos sensores do banco (ADR-0052): o teste abre uma
	 * {@link dev.financas.boot.support.sensors.WorkUnit} e confere os comandos que o repositório executou.
	 */
	public static JdbcClient observedCopyIn(Path dir) {
		return JdbcClient.create(observedDataSourceIn(dir));
	}

	/**
	 * O {@code DataSource} observado de {@link #observedCopyIn}, para o teste que também abre transações do Spring
	 * sobre ele (um {@code DataSourceTransactionManager} e um {@link JdbcClient} sobre o mesmo).
	 */
	public static DataSource observedDataSourceIn(Path dir) {
		return JdbcObserver.wrap(dataSourceIn(dir));
	}

	private static SQLiteDataSource dataSourceIn(Path dir) {
		Path db = TemplateDatabase.copyTo(dir);
		SQLiteConfig config = new SQLiteConfig();
		config.enforceForeignKeys(true);
		SQLiteDataSource dataSource = SqliteFunctions.dataSource(config);
		dataSource.setUrl("jdbc:sqlite:" + db);
		return dataSource;
	}
}
