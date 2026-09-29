package dev.financas.infra.config;

import org.springframework.data.jdbc.core.dialect.JdbcArrayColumns;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;
import org.springframework.data.relational.core.dialect.AnsiDialect;
import org.springframework.data.relational.core.dialect.LockClause;
import org.springframework.data.relational.core.sql.LockOptions;

/**
 * Spring Data JDBC (Boot 4.1) nao tem dialect de SQLite: {@code DialectResolver} falha com
 * {@code NoDialectException} se nenhum bean de {@link JdbcDialect} for fornecido. Como no
 * drum-coach, reaproveitar {@link AnsiDialect} basta para o CRUD usado aqui.
 */
final class SqliteJdbcDialect extends AnsiDialect implements JdbcDialect {

	static final SqliteJdbcDialect INSTANCE = new SqliteJdbcDialect();

	/**
	 * SQLite nao tem {@code SELECT ... FOR UPDATE} (o Spring Data JDBC o usa ao apagar um
	 * agregado com filhos, como o favorecido e seus nomes). Nem precisa: o SQLite ja
	 * serializa as escritas no arquivo.
	 */
	private static final LockClause NO_LOCK = new LockClause() {

		@Override
		public String getLock(LockOptions lockOptions) {
			return "";
		}

		@Override
		public Position getClausePosition() {
			return Position.AFTER_ORDER_BY;
		}
	};

	private SqliteJdbcDialect() {
	}

	@Override
	public LockClause lock() {
		return NO_LOCK;
	}

	@Override
	public JdbcArrayColumns getArraySupport() {
		// SQLite nao tem tipo de coluna array.
		return JdbcArrayColumns.unsupported();
	}
}
