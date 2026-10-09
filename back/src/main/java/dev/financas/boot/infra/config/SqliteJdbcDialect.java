package dev.financas.boot.infra.config;

import org.springframework.data.jdbc.core.dialect.JdbcArrayColumns;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;
import org.springframework.data.relational.core.dialect.AnsiDialect;
import org.springframework.data.relational.core.dialect.LockClause;
import org.springframework.data.relational.core.sql.LockOptions;

/**
 * O Spring Data JDBC não tem dialeto de SQLite (sem um bean de {@link JdbcDialect}, o
 * {@code DialectResolver} falha). O {@link AnsiDialect} basta para o que o Cofre usa, com dois
 * ajustes: sem {@code FOR UPDATE} e sem colunas de array.
 */
final class SqliteJdbcDialect extends AnsiDialect implements JdbcDialect {

	static final SqliteJdbcDialect INSTANCE = new SqliteJdbcDialect();

	/**
	 * O SQLite não tem {@code SELECT ... FOR UPDATE}, que o Spring Data JDBC usa ao apagar um
	 * agregado com filhos. Nem precisa: o SQLite já serializa as escritas no arquivo.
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
		return JdbcArrayColumns.unsupported();
	}
}
