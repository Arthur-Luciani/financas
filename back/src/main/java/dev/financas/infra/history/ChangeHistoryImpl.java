package dev.financas.infra.history;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.application.history.ChangeBatch;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeHistory;
import dev.financas.application.history.TransactionDecision;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.domain.transaction.CategorySource;

/**
 * Implementacao do port {@link ChangeHistory} com {@link JdbcClient}. As tabelas sao so de
 * inclusao (o banco recusa UPDATE e DELETE, V11). O cadastro do favorecido e gravado como
 * fotografia JSON.
 */
@Repository
class ChangeHistoryImpl implements ChangeHistory {

	private final JdbcClient jdbc;
	private final JsonMapper json;

	ChangeHistoryImpl(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	@Override
	public long save(ChangeBatch batch) {
		KeyHolder key = new GeneratedKeyHolder();
		jdbc.sql("INSERT INTO change_batch (at, cause, summary) VALUES (:at, :cause, :summary)")
			.param("at", batch.at().toString())
			.param("cause", batch.cause().name())
			.param("summary", batch.summary())
			.update(key);
		long batchId = key.getKey().longValue();

		for (ChangeBatch.TransactionChange change : batch.transactions()) {
			TransactionDecision b = change.before();
			TransactionDecision a = change.after();
			jdbc.sql("""
					INSERT INTO transaction_change (batch_id, transaction_id,
					    category_id_before, source_before, extraordinary_before, title_before, note_before,
					    category_id_after, source_after, extraordinary_after, title_after, note_after)
					VALUES (:batch, :tx, :cb, :sb, :eb, :tb, :nb, :ca, :sa, :ea, :ta, :na)""")
				.param("batch", batchId)
				.param("tx", change.transactionId())
				.param("cb", b.categoryId())
				.param("sb", b.source() == null ? null : b.source().name())
				.param("eb", b.extraordinary() ? 1 : 0)
				.param("tb", b.title())
				.param("nb", b.note())
				.param("ca", a.categoryId())
				.param("sa", a.source() == null ? null : a.source().name())
				.param("ea", a.extraordinary() ? 1 : 0)
				.param("ta", a.title())
				.param("na", a.note())
				.update();
		}
		for (ChangeBatch.PayeeChange change : batch.payees()) {
			jdbc.sql("INSERT INTO payee_change (batch_id, payee_id, before, after) VALUES (:batch, :payee, :b, :a)")
				.param("batch", batchId)
				.param("payee", change.payeeId())
				.param("b", toJson(change.before()))
				.param("a", toJson(change.after()))
				.update();
		}
		return batchId;
	}

	@Override
	public List<BatchSummary> recent(int limit) {
		return jdbc.sql("""
				SELECT b.id, b.at, b.cause, b.summary,
				    (SELECT count(*) FROM transaction_change t WHERE t.batch_id = b.id) AS tx_count,
				    (SELECT count(*) FROM payee_change p WHERE p.batch_id = b.id) AS payee_count
				FROM change_batch b ORDER BY b.id DESC LIMIT :limit""")
			.param("limit", limit)
			.query((rs, i) -> new BatchSummary(rs.getLong("id"), Instant.parse(rs.getString("at")),
					ChangeCause.valueOf(rs.getString("cause")), rs.getString("summary"), rs.getInt("tx_count"),
					rs.getInt("payee_count")))
			.list();
	}

	@Override
	public List<TransactionEntry> ofTransaction(long transactionId) {
		return jdbc.sql("""
				SELECT b.id, b.at, b.cause, b.summary, t.*
				FROM transaction_change t JOIN change_batch b ON b.id = t.batch_id
				WHERE t.transaction_id = :tx ORDER BY b.id DESC""")
			.param("tx", transactionId)
			.query((rs, i) -> new TransactionEntry(rs.getLong(1), Instant.parse(rs.getString(2)),
					ChangeCause.valueOf(rs.getString(3)), rs.getString(4), decision(rs, "before"),
					decision(rs, "after")))
			.list();
	}

	private static TransactionDecision decision(ResultSet rs, String when) throws SQLException {
		long category = rs.getLong("category_id_" + when);
		Long categoryId = rs.wasNull() ? null : category;
		String source = rs.getString("source_" + when);
		return new TransactionDecision(categoryId, source == null ? null : CategorySource.valueOf(source),
				rs.getInt("extraordinary_" + when) == 1, rs.getString("title_" + when), rs.getString("note_" + when));
	}

	private String toJson(Payee payee) {
		return payee == null ? null : json.writeValueAsString(PayeeSnapshot.of(payee));
	}

	/** A fotografia do cadastro de um favorecido, como fica no historico. */
	record PayeeSnapshot(String nickname, Long defaultCategoryId, boolean self, List<String> aliases,
			List<RuleSnapshot> rules) {

		static PayeeSnapshot of(Payee payee) {
			return new PayeeSnapshot(payee.nickname(), payee.defaultCategoryId(), payee.self(),
					List.copyOf(payee.aliases()), payee.rules().stream().map(RuleSnapshot::of).toList());
		}
	}

	record RuleSnapshot(String direction, BigDecimal amountMin, BigDecimal amountMax, String description, String title,
			Long categoryId) {

		static RuleSnapshot of(PayeeRule rule) {
			return new RuleSnapshot(rule.direction() == null ? null : rule.direction().name(), rule.amountMin(),
					rule.amountMax(), rule.description(), rule.title(), rule.categoryId());
		}
	}
}
