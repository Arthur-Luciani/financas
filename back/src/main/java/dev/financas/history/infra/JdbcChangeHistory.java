package dev.financas.history.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.history.application.ChangeHistory;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.history.application.TrackedAggregates;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeSet;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;

/**
 * O histórico com {@link JdbcClient}. As tabelas são só de inclusão (o banco recusa
 * {@code UPDATE} e {@code DELETE}, V3); cada agregado vira fotografia JSON pelo
 * {@link TrackedAggregate} do seu tipo.
 */
@Repository
public class JdbcChangeHistory implements ChangeHistory {

	/** Largura fixa: a ordem do texto é a ordem do tempo. */
	private static final DateTimeFormatter INSTANT = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

	private static final String SUMMARY = """
			SELECT b.id, b.at, b.cause, b.summary, b.undoes_change_set_id,
			    (SELECT count(*) FROM aggregate_change c WHERE c.change_set_id = b.id) AS change_count,
			    (SELECT max(u.id) FROM change_set u WHERE u.undoes_change_set_id = b.id) AS undone_by
			FROM change_set b""";

	private final JdbcClient jdbc;

	private final TrackedAggregates tracked;

	public JdbcChangeHistory(JdbcClient jdbc, TrackedAggregates tracked) {
		this.jdbc = jdbc;
		this.tracked = tracked;
	}

	@Override
	public long save(Instant at, OpenChangeSet changeSet) {
		KeyHolder key = new GeneratedKeyHolder();
		jdbc.sql("""
				INSERT INTO change_set (at, cause, summary, undoes_change_set_id)
				VALUES (:at, :cause, :summary, :undoes)""")
			.param("at", INSTANT.format(at))
			.param("cause", changeSet.cause().name())
			.param("summary", changeSet.summary())
			.param("undoes", changeSet.undoes())
			.update(key);
		long changeSetId = key.getKey().longValue();
		for (AggregateChange change : changeSet.changes()) {
			TrackedAggregate<Object> aggregate = tracked.get(change.key().type());
			jdbc.sql("""
					INSERT INTO aggregate_change (change_set_id, aggregate_type, aggregate_id, before, after)
					VALUES (:changeSet, :type, :id, :before, :after)""")
				.param("changeSet", changeSetId)
				.param("type", change.key().type())
				.param("id", change.key().id())
				.param("before", change.before() == null ? null : aggregate.toSnapshot(change.before()))
				.param("after", change.after() == null ? null : aggregate.toSnapshot(change.after()))
				.update();
		}
		return changeSetId;
	}

	@Override
	public List<ChangeSetSummary> recent(int limit) {
		return jdbc.sql(SUMMARY + " ORDER BY b.id DESC LIMIT :limit")
			.param("limit", limit)
			.query((rs, i) -> summary(rs))
			.list();
	}

	@Override
	public List<ChangeSetSummary> page(int offset, int limit, Long upTo) {
		return jdbc.sql(SUMMARY + " WHERE b.id <= :upTo ORDER BY b.id DESC LIMIT :limit OFFSET :offset")
			.param("upTo", upTo == null ? Long.MAX_VALUE : upTo)
			.param("limit", limit)
			.param("offset", offset)
			.query((rs, i) -> summary(rs))
			.list();
	}

	@Override
	public int count(Long upTo) {
		return jdbc.sql("SELECT COUNT(*) FROM change_set WHERE id <= :upTo")
			.param("upTo", upTo == null ? Long.MAX_VALUE : upTo)
			.query(Integer.class)
			.single();
	}

	@Override
	@org.jspecify.annotations.Nullable
	public Long newest(Long upTo) {
		return jdbc.sql("SELECT max(id) FROM change_set WHERE id <= :upTo")
			.param("upTo", upTo == null ? Long.MAX_VALUE : upTo)
			.query((rs, i) -> {
				long id = rs.getLong(1);
				return rs.wasNull() ? null : id;
			})
			.list()
			.getFirst();
	}

	@Override
	public List<ChangeSetSummary> touching(AggregateKey key) {
		return jdbc.sql(SUMMARY + """
				 WHERE b.id IN (SELECT c.change_set_id FROM aggregate_change c
				    WHERE c.aggregate_type = :type AND c.aggregate_id = :id)
				ORDER BY b.id DESC""")
			.param("type", key.type())
			.param("id", key.id())
			.query((rs, i) -> summary(rs))
			.list();
	}

	@Override
	public List<ChangeSet> since(Instant from, Set<ChangeCause> causes) {
		if (causes.isEmpty()) {
			return List.of();
		}
		return jdbc.sql(SUMMARY + " WHERE b.at > :from AND b.cause IN (:causes) ORDER BY b.id")
			.param("from", INSTANT.format(from))
			.param("causes", causes.stream().map(ChangeCause::name).toList())
			.query((rs, i) -> summary(rs))
			.list()
			.stream()
			.map(s -> new ChangeSet(s.id(), s.at(), s.cause(), s.summary(), s.undoes(), s.undoneBy(),
					changesOf(s.id())))
			.toList();
	}

	@Override
	public Optional<ChangeSet> find(long changeSetId) {
		return jdbc.sql(SUMMARY + " WHERE b.id = :id")
			.param("id", changeSetId)
			.query((rs, i) -> summary(rs))
			.optional()
			.map(s -> new ChangeSet(s.id(), s.at(), s.cause(), s.summary(), s.undoes(), s.undoneBy(),
					changesOf(changeSetId)));
	}

	@Override
	public List<ChangeSetSummary> laterTouching(long changeSetId, Collection<AggregateKey> keys) {
		if (keys.isEmpty()) {
			return List.of();
		}
		List<String> conditions = new ArrayList<>();
		for (int i = 0; i < keys.size(); i++) {
			conditions.add("(c.aggregate_type = :type" + i + " AND c.aggregate_id = :id" + i + ")");
		}
		StatementSpec spec = jdbc.sql(SUMMARY + " WHERE b.id > :changeSet AND EXISTS (SELECT 1 FROM aggregate_change c"
				+ " WHERE c.change_set_id = b.id AND (" + String.join(" OR ", conditions) + ")) ORDER BY b.id DESC")
			.param("changeSet", changeSetId);
		int i = 0;
		for (AggregateKey key : keys) {
			spec = spec.param("type" + i, key.type()).param("id" + i, key.id());
			i++;
		}
		return spec.query((rs, row) -> summary(rs)).list();
	}

	private List<AggregateChange> changesOf(long changeSetId) {
		return jdbc.sql("""
				SELECT aggregate_type, aggregate_id, before, after FROM aggregate_change
				WHERE change_set_id = :changeSet ORDER BY id""")
			.param("changeSet", changeSetId)
			.query((rs, i) -> {
				String type = rs.getString("aggregate_type");
				TrackedAggregate<Object> aggregate = tracked.get(type);
				String before = rs.getString("before");
				String after = rs.getString("after");
				return new AggregateChange(new AggregateKey(type, rs.getLong("aggregate_id")),
						before == null ? null : aggregate.fromSnapshot(before),
						after == null ? null : aggregate.fromSnapshot(after));
			})
			.list();
	}

	private static ChangeSetSummary summary(ResultSet rs) throws SQLException {
		long undoes = rs.getLong("undoes_change_set_id");
		Long undoesId = rs.wasNull() ? null : undoes;
		long undoneBy = rs.getLong("undone_by");
		Long undoneById = rs.wasNull() ? null : undoneBy;
		return new ChangeSetSummary(rs.getLong("id"), Instant.parse(rs.getString("at")),
				ChangeCause.valueOf(rs.getString("cause")), rs.getString("summary"), rs.getInt("change_count"),
				undoesId, undoneById);
	}
}
