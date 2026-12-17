package dev.financas.boot.infra.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

import org.sqlite.Collation;
import org.sqlite.Function;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteConnection;
import org.sqlite.SQLiteDataSource;

import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.PayeeNames;

/**
 * O que só o Java sabe calcular e o SQL da lista de Favorecidos precisa para ordenar e buscar (#574, etapa 2;
 * ADR-0055, item 3), registrado em cada conexão que o app abre. Nada é guardado: o SQL chama o mesmo código do domínio
 * que a tela usa, e a ordem e a busca ficam as de antes. O preço é que esse SQL só roda numa conexão aberta pelo app
 * (o {@code sqlite3} de linha de comando não conhece estas funções).
 *
 * <ul>
 * <li>{@code lower_root(texto)}: o minúsculo do Java ({@code toLowerCase(Locale.ROOT)}); o {@code lower()} do SQLite
 * só converte ASCII, e "Água" não acharia "água".</li>
 * <li>{@code is_blank(texto)}: 1 se o texto é nulo ou só tem espaço no sentido do Java ({@code String.isBlank}).</li>
 * <li>{@code company_name(fantasia, razão)}: o nome da empresa como o favorecido o mostra
 * ({@link Company#displayName(String, String)} e {@link PayeeNames#fitting}); nulo se não cabe.</li>
 * <li>{@code truncation_of(curto, longo)}: 1 se o curto parece o longo cortado pelo banco
 * ({@link CounterpartyNames#truncationOf}, o "Juntar?", #574, etapa 3); o SQL só acha os candidatos pelo índice.</li>
 * <li>a ordenação {@code JAVA}: a de {@code String.compareTo} (por unidade UTF-16), que é a ordem da tela; a
 * {@code BINARY} do SQLite compara por ponto de código e difere dela fora do plano básico.</li>
 * </ul>
 */
public final class SqliteFunctions {

	/** O tipo {@code NULL} do valor de um argumento ({@code sqlite3_value_type}). */
	private static final int SQLITE_NULL = 5;

	private SqliteFunctions() {
	}

	/** Um {@code DataSource} do SQLite que registra as funções em cada conexão que abre. */
	public static SQLiteDataSource dataSource(SQLiteConfig config) {
		return new SQLiteDataSource(config) {

			@Override
			public SQLiteConnection getConnection(String username, String password) throws SQLException {
				SQLiteConnection connection = super.getConnection(username, password);
				register(connection);
				return connection;
			}
		};
	}

	/** Registra as funções e a ordenação na conexão. */
	public static void register(Connection connection) throws SQLException {
		Function.create(connection, "lower_root", new Text(text -> text.toLowerCase(Locale.ROOT)), 1,
				Function.FLAG_DETERMINISTIC);
		Function.create(connection, "is_blank", new Function() {

			@Override
			protected void xFunc() throws SQLException {
				String text = value_type(0) == SQLITE_NULL ? null : value_text(0);
				result(text == null || text.isBlank() ? 1 : 0);
			}
		}, 1, Function.FLAG_DETERMINISTIC);
		Function.create(connection, "company_name", new Function() {

			@Override
			protected void xFunc() throws SQLException {
				String tradeName = value_type(0) == SQLITE_NULL ? null : value_text(0);
				String legalName = value_type(1) == SQLITE_NULL ? null : value_text(1);
				String name = PayeeNames.fitting(Company.displayName(tradeName, legalName)).orElse(null);
				if (name == null) {
					result();
				}
				else {
					result(name);
				}
			}
		}, 2, Function.FLAG_DETERMINISTIC);
		Function.create(connection, "truncation_of", new Function() {

			@Override
			protected void xFunc() throws SQLException {
				boolean cut = value_type(0) != SQLITE_NULL && value_type(1) != SQLITE_NULL
						&& CounterpartyNames.truncationOf(value_text(0), value_text(1));
				result(cut ? 1 : 0);
			}
		}, 2, Function.FLAG_DETERMINISTIC);
		Collation.create(connection, "JAVA", new Collation() {

			@Override
			protected int xCompare(String left, String right) {
				return left.compareTo(right);
			}
		});
	}

	/** Uma função de um argumento de texto; nulo dá nulo. */
	private static final class Text extends Function {

		private final java.util.function.Function<String, String> body;

		Text(java.util.function.Function<String, String> body) {
			this.body = body;
		}

		@Override
		protected void xFunc() throws SQLException {
			if (value_type(0) == SQLITE_NULL) {
				result();
				return;
			}
			result(body.apply(value_text(0)));
		}
	}
}
