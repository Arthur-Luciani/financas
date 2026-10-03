package dev.financas.infra.rule;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.TransactionKind;

/** Implementacao do port {@link RuleRepository} com {@link JdbcClient} (tabela {@code rule}). */
@Repository("jdbcRuleRepository")
class RuleRepositoryImpl implements RuleRepository {

	private static final String COLUMNS = """
			priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text,
			kinds, direction, amount_min, amount_max, day_min, day_max, title, category_id, extraordinary""";

	private static final String VALUES = """
			:priority, :enabled, :payee, :cop, :ctext, :dop, :dtext, :kinds, :direction, :min, :max, :dmin,
			:dmax, :title, :category, :extraordinary""";

	private final JdbcClient jdbc;

	RuleRepositoryImpl(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Rule save(Rule rule) {
		String now = Instant.now().toString();
		if (rule.id() == null) {
			KeyHolder key = new GeneratedKeyHolder();
			bind(jdbc.sql("INSERT INTO rule (" + COLUMNS + ", created_at, updated_at) VALUES (" + VALUES
					+ ", :now, :now)"), rule)
				.param("now", now)
				.update(key);
			return rule.withId(key.getKey().longValue());
		}
		bind(jdbc.sql("""
				UPDATE rule SET priority = :priority, enabled = :enabled, payee_id = :payee,
				    counterparty_op = :cop, counterparty_text = :ctext, description_op = :dop,
				    description_text = :dtext, kinds = :kinds, direction = :direction, amount_min = :min,
				    amount_max = :max, day_min = :dmin, day_max = :dmax, title = :title, category_id = :category,
				    extraordinary = :extraordinary, updated_at = :now
				WHERE id = :id"""), rule)
			.param("now", now)
			.param("id", rule.id())
			.update();
		return rule;
	}

	@Override
	public Rule restore(Rule rule) {
		if (findById(rule.id()).isPresent()) {
			return save(rule);
		}
		String now = Instant.now().toString();
		bind(jdbc.sql("INSERT INTO rule (id, " + COLUMNS + ", created_at, updated_at) VALUES (:id, " + VALUES
				+ ", :now, :now)"), rule)
			.param("id", rule.id())
			.param("now", now)
			.update();
		return rule;
	}

	@Override
	public Optional<Rule> findById(long id) {
		return jdbc.sql("SELECT id, " + COLUMNS + " FROM rule WHERE id = :id")
			.param("id", id)
			.query((rs, i) -> toDomain(rs))
			.optional();
	}

	@Override
	public List<Rule> findAll() {
		return jdbc.sql("SELECT id, " + COLUMNS + " FROM rule ORDER BY priority, id").query((rs, i) -> toDomain(rs)).list();
	}

	@Override
	public void deleteById(long id) {
		jdbc.sql("DELETE FROM rule WHERE id = :id").param("id", id).update();
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, Rule r) {
		TextMatch c = r.counterparty();
		TextMatch d = r.description();
		return spec.param("priority", r.priority())
			.param("enabled", r.enabled() ? 1 : 0)
			.param("payee", r.payeeId())
			.param("cop", c == null ? null : c.op().name())
			.param("ctext", c == null ? null : c.text())
			.param("dop", d == null ? null : d.op().name())
			.param("dtext", d == null ? null : d.text())
			.param("kinds", r.kinds().isEmpty() ? null
					: r.kinds().stream().map(Enum::name).sorted().collect(Collectors.joining(",")))
			.param("direction", r.direction() == null ? null : r.direction().name())
			.param("min", r.amountMin() == null ? null : r.amountMin().toPlainString())
			.param("max", r.amountMax() == null ? null : r.amountMax().toPlainString())
			.param("dmin", r.dayMin())
			.param("dmax", r.dayMax())
			.param("title", r.title())
			.param("category", r.categoryId())
			.param("extraordinary", r.extraordinary() ? 1 : 0);
	}

	private static Rule toDomain(ResultSet rs) throws SQLException {
		return new Rule(rs.getLong("id"), rs.getInt("priority"), rs.getInt("enabled") == 1, longOrNull(rs, "payee_id"),
				text(rs, "counterparty"), text(rs, "description"), kinds(rs.getString("kinds")),
				rs.getString("direction") == null ? null : Rule.Direction.valueOf(rs.getString("direction")),
				decimal(rs.getString("amount_min")), decimal(rs.getString("amount_max")), intOrNull(rs, "day_min"),
				intOrNull(rs, "day_max"), rs.getString("title"), longOrNull(rs, "category_id"),
				rs.getInt("extraordinary") == 1);
	}

	private static TextMatch text(ResultSet rs, String prefix) throws SQLException {
		String op = rs.getString(prefix + "_op");
		return op == null ? null : new TextMatch(TextMatch.Op.valueOf(op), rs.getString(prefix + "_text"));
	}

	private static Set<TransactionKind> kinds(String text) {
		if (text == null || text.isBlank()) {
			return Set.of();
		}
		return Arrays.stream(text.split(","))
			.map(String::strip)
			.map(TransactionKind::valueOf)
			.collect(Collectors.toCollection(() -> EnumSet.noneOf(TransactionKind.class)));
	}

	private static BigDecimal decimal(String text) {
		return text == null ? null : new BigDecimal(text);
	}

	private static Long longOrNull(ResultSet rs, String column) throws SQLException {
		long value = rs.getLong(column);
		return rs.wasNull() ? null : value;
	}

	private static Integer intOrNull(ResultSet rs, String column) throws SQLException {
		int value = rs.getInt(column);
		return rs.wasNull() ? null : value;
	}
}
