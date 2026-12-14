package dev.financas.classification.infra.rule;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.infra.StampColumns;
import dev.financas.history.application.TransactionReads;
import dev.financas.ledger.domain.transaction.Channel;

/** As regras com {@link JdbcClient}, uma linha por regra; os meios como {@code "PIX,TED"}. */
@Repository
public class JdbcRuleRepository implements RuleRepository {

	private static final String COLUMNS = """
			priority, enabled, payee_id, counterparty_op, counterparty_text, description_op, description_text,
			channels, direction, amount_min, amount_max, day_min, day_max, account_id, document, title,
			counter_account_id, extraordinary, created_at, updated_at""";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem transação do Spring (os testes de repositório): nada a esquecer. */
	public JdbcRuleRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	/**
	 * Toda gravação esquece as regras lidas pela transação do banco (ADR-0053): as candidatas do
	 * {@link JdbcCandidateRuleRepository} são lidas por ela.
	 */
	@Autowired
	public JdbcRuleRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	@Override
	public List<Rule> findAll() {
		return jdbc.sql("SELECT * FROM rule ORDER BY priority, id").query((rs, i) -> map(rs)).list();
	}

	@Override
	public List<Rule> findByIds(Collection<Long> ids) {
		List<Rule> found = new ArrayList<>(byIds(ids).values());
		found.sort(Comparator.comparingInt(Rule::priority).thenComparing(Rule::id));
		return found;
	}

	/** Uma regra pelo id, no {@link TransactionReads} (o tipo das candidatas, esquecido em toda gravação). */
	private record ById(long id) {
	}

	/**
	 * As regras pelo id, as que a transação do banco ainda não leu numa consulta por pedaço (ADR-0053): o caso de uso,
	 * o "antes" do histórico e o fechamento da alteração não releem a mesma regra.
	 */
	private Map<Long, Rule> byIds(Collection<Long> ids) {
		Map<Long, Rule> byId = new LinkedHashMap<>();
		reads.readAll(JdbcCandidateRuleRepository.KIND, ids.stream().map(ById::new).toList(), keys -> {
			List<Long> all = List.copyOf(new TreeSet<>(keys.stream().map(ById::id).toList()));
			Map<ById, Rule> found = new HashMap<>();
			for (int from = 0; from < all.size(); from += 400) {
				jdbc.sql("SELECT * FROM rule WHERE id IN (:ids)")
					.param("ids", all.subList(from, Math.min(all.size(), from + 400)))
					.query((rs, i) -> map(rs))
					.list()
					.forEach(rule -> found.put(new ById(rule.id()), rule));
			}
			return found;
		}).forEach((key, rule) -> byId.put(key.id(), rule));
		return byId;
	}

	@Override
	public List<Rule> findByPayee(long payeeId) {
		return findByPayees(List.of(payeeId));
	}

	@Override
	public boolean existsWithPayee(long payeeId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM rule WHERE payee_id = :payee)")
			.param("payee", payeeId)
			.query(Integer.class)
			.single() == 1;
	}

	@Override
	public List<Rule> findByPriorityBetween(int from, int to) {
		return jdbc.sql("SELECT * FROM rule WHERE priority BETWEEN :from AND :to ORDER BY priority, id")
			.param("from", from)
			.param("to", to)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public OptionalInt maxPriority() {
		return extreme("DESC");
	}

	@Override
	public OptionalInt minPriority() {
		return extreme("ASC");
	}

	private OptionalInt extreme(String order) {
		return jdbc.sql("SELECT priority FROM rule ORDER BY priority " + order + " LIMIT 1")
			.query(Integer.class)
			.optional()
			.map(OptionalInt::of)
			.orElseGet(OptionalInt::empty);
	}

	/** A especificidade da regra em SQL: uma condição preenchida vale um ({@code Rule.Conditions.specificity}). */
	private static final String SPECIFICITY = """
			(payee_id IS NOT NULL) + (counterparty_op IS NOT NULL) + (description_op IS NOT NULL)
			    + (channels IS NOT NULL) + (direction IS NOT NULL) + (amount_min IS NOT NULL OR amount_max IS NOT NULL)
			    + (day_min IS NOT NULL OR day_max IS NOT NULL) + (account_id IS NOT NULL) + (document IS NOT NULL)""";

	@Override
	public List<Rule> findEffective(Boolean enabled, int limit, int offset) {
		return jdbc.sql("SELECT * FROM rule " + (enabled == null ? "" : "WHERE enabled = " + (enabled ? 1 : 0))
				+ " ORDER BY (" + SPECIFICITY + ") DESC, priority, id LIMIT :limit OFFSET :offset")
			.param("limit", limit)
			.param("offset", offset)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public Totals totals(Instant since) {
		// julianday compara instantes, não o texto (o ISO-8601 varia nas frações de segundo); sem criação, NULL não soma
		return jdbc.sql("""
				SELECT count(*) AS total, coalesce(sum(enabled = 0), 0) AS off,
				    coalesce(sum(julianday(created_at) >= julianday(:since)), 0) AS recent
				FROM rule""")
			.param("since", since.toString())
			.query((rs, i) -> new Totals(rs.getInt("total"), rs.getInt("off"), rs.getInt("recent")))
			.single();
	}

	@Override
	public Map<Long, Integer> positionsOf(Collection<Long> ids) {
		Map<Long, Integer> positions = new HashMap<>();
		if (ids.isEmpty()) {
			return positions;
		}
		jdbc.sql("SELECT id, pos FROM (SELECT id, ROW_NUMBER() OVER (ORDER BY (" + SPECIFICITY
				+ ") DESC, priority, id) AS pos FROM rule) WHERE id IN (:ids)")
			.param("ids", List.copyOf(ids))
			.query((rs, i) -> positions.put(rs.getLong("id"), rs.getInt("pos")))
			.list();
		return positions;
	}

	@Override
	public Optional<Rule> neighbor(Rule rule, int delta, Scope scope) {
		String inScope = switch (scope) {
			case ALL -> "";
			case PAYEE -> " AND payee_id = :payee";
			case GENERAL -> " AND payee_id IS NULL";
		};
		String spec = "(" + SPECIFICITY + ")";
		StatementSpec query;
		if (delta < 0) {
			query = jdbc.sql("SELECT * FROM rule WHERE (" + spec + " > :spec OR (" + spec
					+ " = :spec AND (priority < :priority OR (priority = :priority AND id < :id))))" + inScope
					+ " ORDER BY " + spec + " ASC, priority DESC, id DESC LIMIT 1");
		}
		else {
			query = jdbc.sql("SELECT * FROM rule WHERE (" + spec + " < :spec OR (" + spec
					+ " = :spec AND (priority > :priority OR (priority = :priority AND id > :id))))" + inScope
					+ " ORDER BY " + spec + " DESC, priority, id LIMIT 1");
		}
		query = query.param("spec", rule.when().specificity()).param("priority", rule.priority()).param("id", rule.id());
		if (scope == Scope.PAYEE) {
			query = query.param("payee", rule.when().payeeId());
		}
		return query.query((rs, i) -> map(rs)).optional();
	}

	@Override
	public List<Rule> findByPayees(Collection<Long> payeeIds) {
		List<Rule> found = new ArrayList<>();
		rulesOfPayees(jdbc, reads, payeeIds).values().forEach(found::addAll);
		found.sort(Comparator.comparingInt(Rule::priority).thenComparing(Rule::id));
		return found;
	}

	/** As regras de um favorecido, no {@link TransactionReads}: a mesma chave aqui e nas candidatas. */
	private record OfPayee(long payeeId) {
	}

	/**
	 * As regras de cada favorecido (todas, ligadas ou não), pelo {@link TransactionReads}: as que a transação do banco
	 * ainda não leu numa consulta por pedaço de ids; o favorecido sem regra fica com a lista vazia. As candidatas
	 * ({@link JdbcCandidateRuleRepository}) e o {@link #findByPayees} dividem a mesma leitura.
	 */
	static Map<Long, List<Rule>> rulesOfPayees(JdbcClient jdbc, TransactionReads reads, Collection<Long> payeeIds) {
		Map<Long, List<Rule>> byId = new LinkedHashMap<>();
		reads.readAll(JdbcCandidateRuleRepository.KIND, payeeIds.stream().map(OfPayee::new).toList(), keys -> {
			Map<OfPayee, List<Rule>> byPayee = new HashMap<>();
			keys.forEach(key -> byPayee.put(key, new ArrayList<>()));
			List<Long> all = List.copyOf(new TreeSet<>(keys.stream().map(OfPayee::payeeId).toList()));
			for (int from = 0; from < all.size(); from += 400) {
				jdbc.sql("SELECT * FROM rule WHERE payee_id IN (:ids)")
					.param("ids", all.subList(from, Math.min(all.size(), from + 400)))
					.query((rs, i) -> map(rs))
					.list()
					.forEach(rule -> byPayee.get(new OfPayee(rule.when().payeeId())).add(rule));
			}
			Map<OfPayee, List<Rule>> immutable = new HashMap<>();
			byPayee.forEach((key, rules) -> immutable.put(key, List.copyOf(rules)));
			return immutable;
		}).forEach((key, rules) -> byId.put(key.payeeId(), rules));
		return byId;
	}

	@Override
	public List<Rule> findGeneral(int limit) {
		return jdbc.sql("SELECT * FROM rule WHERE payee_id IS NULL ORDER BY (" + SPECIFICITY
				+ ") DESC, priority, id LIMIT :limit")
			.param("limit", limit)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public int countGeneral() {
		return jdbc.sql("SELECT count(*) FROM rule WHERE payee_id IS NULL").query(Integer.class).single();
	}

	@Override
	public int count() {
		return jdbc.sql("SELECT count(*) FROM rule").query(Integer.class).single();
	}

	@Override
	public Optional<Rule> findById(long id) {
		return Optional.ofNullable(byIds(List.of(id)).get(id));
	}

	@Override
	public Rule save(Rule rule) {
		reads.wrote(JdbcCandidateRuleRepository.KIND);
		// com id, o UPDATE primeiro: sem uma leitura para saber se a regra existe (#565)
		if (rule.id() != null && params(jdbc.sql("""
					UPDATE rule SET priority = :priority, enabled = :enabled, payee_id = :payeeId,
					    counterparty_op = :counterpartyOp, counterparty_text = :counterpartyText,
					    description_op = :descriptionOp, description_text = :descriptionText, channels = :channels,
					    direction = :direction, amount_min = :amountMin, amount_max = :amountMax, day_min = :dayMin,
					    day_max = :dayMax, account_id = :accountId, document = :document, title = :title,
					    counter_account_id = :counterAccountId, extraordinary = :extraordinary,
					    created_at = :createdAt, updated_at = :updatedAt
					WHERE id = :id"""), rule).update() > 0) {
			return findById(rule.id()).orElseThrow();
		}
		KeyHolder key = new GeneratedKeyHolder();
		params(jdbc.sql("INSERT INTO rule (id, " + COLUMNS + """
				) VALUES (:id, :priority, :enabled, :payeeId, :counterpartyOp, :counterpartyText, :descriptionOp,
				    :descriptionText, :channels, :direction, :amountMin, :amountMax, :dayMin, :dayMax, :accountId,
				    :document, :title, :counterAccountId, :extraordinary, :createdAt, :updatedAt)"""), rule).update(key);
		return findById(rule.id() != null ? rule.id() : key.getKey().longValue()).orElseThrow();
	}

	@Override
	public void delete(long id) {
		reads.wrote(JdbcCandidateRuleRepository.KIND);
		jdbc.sql("DELETE FROM rule WHERE id = :id").param("id", id).update();
	}

	private static StatementSpec params(StatementSpec spec, Rule rule) {
		Rule.Conditions when = rule.when();
		return spec.param("id", rule.id())
			.param("priority", rule.priority())
			.param("enabled", rule.enabled() ? 1 : 0)
			.param("payeeId", when.payeeId())
			.param("counterpartyOp", when.counterparty() == null ? null : when.counterparty().op().name())
			.param("counterpartyText", when.counterparty() == null ? null : when.counterparty().text())
			.param("descriptionOp", when.description() == null ? null : when.description().op().name())
			.param("descriptionText", when.description() == null ? null : when.description().text())
			.param("channels", when.channels().isEmpty() ? null
					: when.channels().stream().map(Channel::name).sorted().collect(Collectors.joining(",")))
			.param("direction", when.direction() == null ? null : when.direction().name())
			.param("amountMin", when.amountMin() == null ? null : when.amountMin().toPlainString())
			.param("amountMax", when.amountMax() == null ? null : when.amountMax().toPlainString())
			.param("dayMin", when.dayMin())
			.param("dayMax", when.dayMax())
			.param("accountId", when.accountId())
			.param("document", when.document())
			.param("title", rule.then().title())
			.param("counterAccountId", rule.then().counterAccountId())
			.param("extraordinary", rule.then().extraordinary() ? 1 : 0)
			.param("createdAt", StampColumns.createdAt(rule.stamp()))
			.param("updatedAt", StampColumns.updatedAt(rule.stamp()));
	}

	static Rule map(ResultSet rs) throws SQLException {
		String channels = rs.getString("channels");
		String direction = rs.getString("direction");
		Rule.Conditions when = new Rule.Conditions(longOrNull(rs, "payee_id"),
				textMatch(rs.getString("counterparty_op"), rs.getString("counterparty_text")),
				textMatch(rs.getString("description_op"), rs.getString("description_text")),
				channels == null ? Set.of()
						: Arrays.stream(channels.split(",")).map(Channel::valueOf).collect(Collectors.toSet()),
				direction == null ? null : Direction.valueOf(direction), decimal(rs.getString("amount_min")),
				decimal(rs.getString("amount_max")), intOrNull(rs, "day_min"), intOrNull(rs, "day_max"),
				longOrNull(rs, "account_id"), rs.getString("document"));
		return new Rule(rs.getLong("id"), rs.getInt("priority"), rs.getInt("enabled") == 1, when,
				new Rule.Actions(rs.getString("title"), longOrNull(rs, "counter_account_id"),
						rs.getInt("extraordinary") == 1),
				StampColumns.read(rs));
	}

	private static TextMatch textMatch(String op, String text) {
		return op == null ? null : new TextMatch(TextMatch.Op.valueOf(op), text);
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
