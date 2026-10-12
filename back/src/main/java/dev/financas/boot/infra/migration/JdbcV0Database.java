package dev.financas.boot.infra.migration;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;
import org.sqlite.SQLiteConfig;

import dev.financas.boot.application.migration.V0Database;
import dev.financas.boot.domain.migration.V0Category;
import dev.financas.boot.domain.migration.V0Data;
import dev.financas.boot.domain.migration.V0Payee;
import dev.financas.boot.domain.migration.V0Rule;
import dev.financas.boot.domain.migration.V0Transaction;
import dev.financas.classification.domain.rule.Direction;

/**
 * Lê o {@code financas.db} do app antigo numa conexão própria, só de leitura: o arquivo nunca muda.
 * Só aceita o banco na última versão do app antigo (a migração V16), que é a que o schema abaixo
 * conhece. Traduz o vocabulário de lá: os tipos do Santander viram meios ({@link KindChannels}) e a
 * conta do extrato, o número dela.
 */
@Component
public class JdbcV0Database implements V0Database {

	/** A última migração do app antigo. */
	static final int LAST_VERSION = 16;

	@Override
	public V0Data read(Path file) {
		if (!Files.isRegularFile(file)) {
			throw new IllegalArgumentException("O banco do app antigo não existe: " + file);
		}
		SQLiteConfig config = new SQLiteConfig();
		config.setReadOnly(true);
		try (Connection connection = config.createConnection("jdbc:sqlite:" + file.toAbsolutePath())) {
			JdbcClient jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			requireLastVersion(jdbc, file);
			return new V0Data(categories(jdbc), payees(jdbc), rules(jdbc), ignoredRecurring(jdbc),
					transactions(jdbc));
		}
		catch (SQLException e) {
			throw new IllegalArgumentException("Não deu para ler o banco do app antigo: " + e.getMessage(), e);
		}
	}

	private static void requireLastVersion(JdbcClient jdbc, Path file) {
		List<Integer> versions;
		try {
			versions = jdbc.sql("SELECT version FROM flyway_schema_history WHERE success = 1 AND version IS NOT NULL")
				.query(String.class)
				.list()
				.stream()
				.map(Integer::valueOf)
				.toList();
		}
		catch (RuntimeException e) {
			throw new IllegalArgumentException(file + " não é um banco do app antigo", e);
		}
		int last = versions.stream().mapToInt(Integer::intValue).max().orElse(0);
		if (last != LAST_VERSION) {
			throw new IllegalArgumentException("O banco do app antigo está na versão " + last + "; a migração lê só a "
					+ LAST_VERSION + ", a última do app antigo");
		}
	}

	private static List<V0Category> categories(JdbcClient jdbc) {
		return jdbc.sql("SELECT id, name, parent_id, position, archived, code FROM category ORDER BY id")
			.query((rs, n) -> new V0Category(rs.getLong("id"), rs.getString("name"), longOrNull(rs, "parent_id"),
					rs.getInt("position"), rs.getInt("archived") == 1, "NOT_SPENDING".equals(rs.getString("code"))))
			.list();
	}

	private static List<V0Payee> payees(JdbcClient jdbc) {
		Map<Long, List<String>> names = jdbc
			.sql("SELECT payee_id, counterparty_key FROM payee_alias ORDER BY payee_id, counterparty_key")
			.query((rs, n) -> Map.entry(rs.getLong("payee_id"), rs.getString("counterparty_key")))
			.list()
			.stream()
			.collect(Collectors.groupingBy(Map.Entry::getKey, LinkedHashMap::new,
					Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
		return jdbc.sql("SELECT id, nickname, default_category_id, is_self FROM payee ORDER BY id")
			.query((rs, n) -> new V0Payee(rs.getLong("id"), rs.getString("nickname"),
					longOrNull(rs, "default_category_id"), rs.getInt("is_self") == 1,
					names.getOrDefault(rs.getLong("id"), List.of())))
			.list();
	}

	private static List<V0Rule> rules(JdbcClient jdbc) {
		return jdbc.sql("""
				SELECT id, priority, enabled, payee_id, counterparty_op, counterparty_text, description_op,
				       description_text, kinds, direction, amount_min, amount_max, day_min, day_max, title,
				       category_id, extraordinary
				FROM rule ORDER BY priority, id""")
			.query((rs, n) -> {
				KindChannels kinds = KindChannels.of(kinds(rs.getString("kinds")));
				String direction = rs.getString("direction");
				return new V0Rule(rs.getLong("id"), rs.getInt("priority"), rs.getInt("enabled") == 1,
						longOrNull(rs, "payee_id"), rs.getString("counterparty_op"), rs.getString("counterparty_text"),
						rs.getString("description_op"), rs.getString("description_text"), kinds.channels(),
						direction != null ? Direction.valueOf(direction) : kinds.direction(),
						decimal(rs.getString("amount_min")), decimal(rs.getString("amount_max")), intOrNull(rs, "day_min"),
						intOrNull(rs, "day_max"), rs.getString("title"), longOrNull(rs, "category_id"),
						rs.getInt("extraordinary") == 1);
			})
			.list();
	}

	private static List<String> ignoredRecurring(JdbcClient jdbc) {
		return jdbc.sql("SELECT group_key FROM recurring_ignored ORDER BY group_key").query(String.class).list();
	}

	private static List<V0Transaction> transactions(JdbcClient jdbc) {
		return jdbc.sql("""
				SELECT t.id, s.account, t.posted_on, t.amount, t.counterparty, t.payee_id
				FROM bank_transaction t JOIN statement s ON s.id = t.statement_id
				ORDER BY t.posted_on, t.id""")
			.query((rs, n) -> new V0Transaction(rs.getLong("id"), accountNumber(rs.getString("account")),
					LocalDate.parse(rs.getString("posted_on")), new BigDecimal(rs.getString("amount")),
					rs.getString("counterparty"), longOrNull(rs, "payee_id")))
			.list();
	}

	/** O número da conta do extrato ({@code santander:0938/01.027295-4} → {@code 01.027295-4}). */
	static String accountNumber(String statementAccount) {
		String account = statementAccount.substring(statementAccount.lastIndexOf(':') + 1);
		return account.substring(account.indexOf('/') + 1);
	}

	private static Set<String> kinds(String kinds) {
		return kinds == null || kinds.isBlank() ? Set.of()
				: Arrays.stream(kinds.split(",")).map(String::strip).filter(kind -> !kind.isEmpty())
					.collect(Collectors.toSet());
	}

	private static Long longOrNull(ResultSet rs, String column) throws SQLException {
		long value = rs.getLong(column);
		return rs.wasNull() ? null : value;
	}

	private static Integer intOrNull(ResultSet rs, String column) throws SQLException {
		int value = rs.getInt(column);
		return rs.wasNull() ? null : value;
	}

	private static BigDecimal decimal(String value) {
		return value == null ? null : new BigDecimal(value);
	}
}
