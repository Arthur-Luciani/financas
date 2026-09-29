package dev.financas.infra.config;

import org.springframework.data.jdbc.core.dialect.JdbcArrayColumns;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;
import org.springframework.data.relational.core.dialect.AnsiDialect;

/**
 * Spring Data JDBC (Boot 4.1) nao tem dialect de SQLite: {@code DialectResolver} falha com
 * {@code NoDialectException} se nenhum bean de {@link JdbcDialect} for fornecido. Como no
 * drum-coach, reaproveitar {@link AnsiDialect} basta para o CRUD usado aqui.
 */
final class SqliteJdbcDialect extends AnsiDialect implements JdbcDialect {

	static final SqliteJdbcDialect INSTANCE = new SqliteJdbcDialect();

	private SqliteJdbcDialect() {
	}

	@Override
	public JdbcArrayColumns getArraySupport() {
		// SQLite nao tem tipo de coluna array.
		return JdbcArrayColumns.unsupported();
	}
}
