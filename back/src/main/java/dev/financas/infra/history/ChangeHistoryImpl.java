package dev.financas.infra.history;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.application.history.ChangeBatch;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeHistory;
import dev.financas.application.history.TransactionDecision;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Implementacao do port {@link ChangeHistory} com {@link JdbcClient}. As tabelas sao so de
 * inclusao (o banco recusa UPDATE e DELETE, V11, V13 e V14). O cadastro do favorecido, as
 * regras e os fatos de uma transacao relida sao gravados como fotografia JSON e remontados
 * para desfazer.
 */
@Repository
class ChangeHistoryImpl implements ChangeHistory {

	private static final String SUMMARY_COLUMNS = """
			SELECT b.id, b.at, b.cause, b.summary, b.undoes_batch_id,
			    (SELECT count(*) FROM transaction_change t WHERE t.batch_id = b.id) AS tx_count,
			    (SELECT count(*) FROM payee_change p WHERE p.batch_id = b.id) AS payee_count,
			    (SELECT count(*) FROM rule_change r WHERE r.batch_id = b.id) AS rule_count,
			    (SELECT max(u.id) FROM change_batch u WHERE u.undoes_batch_id = b.id) AS undone_by
			FROM change_batch b""";

	private final JdbcClient jdbc;
	private final JsonMapper json;

	ChangeHistoryImpl(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	@Override
	public long save(ChangeBatch batch) {
		KeyHolder key = new GeneratedKeyHolder();
		jdbc.sql("""
				INSERT INTO change_batch (at, cause, summary, undoes_batch_id)
				VALUES (:at, :cause, :summary, :undoes)""")
			.param("at", batch.at().toString())
			.param("cause", batch.cause().name())
			.param("summary", batch.summary())
			.param("undoes", batch.undoes())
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
		for (ChangeBatch.RuleChange change : batch.rules()) {
			jdbc.sql("INSERT INTO rule_change (batch_id, rule_id, before, after) VALUES (:batch, :rule, :b, :a)")
				.param("batch", batchId)
				.param("rule", change.ruleId())
				.param("b", toJson(change.before()))
				.param("a", toJson(change.after()))
				.update();
		}
		for (ChangeBatch.FactChange change : batch.facts()) {
			jdbc.sql("""
					INSERT INTO transaction_fact_change (batch_id, transaction_id, before, after)
					VALUES (:batch, :tx, :b, :a)""")
				.param("batch", batchId)
				.param("tx", change.transactionId())
				.param("b", toJson(change.before()))
				.param("a", toJson(change.after()))
				.update();
		}
		return batchId;
	}

	@Override
	public List<BatchSummary> recent(int limit) {
		return jdbc.sql(SUMMARY_COLUMNS + " ORDER BY b.id DESC LIMIT :limit")
			.param("limit", limit)
			.query((rs, i) -> summary(rs))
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

	@Override
	public Optional<StoredBatch> find(long batchId) {
		Optional<BatchSummary> summary = jdbc.sql(SUMMARY_COLUMNS + " WHERE b.id = :id")
			.param("id", batchId)
			.query((rs, i) -> summary(rs))
			.optional();
		return summary.map(s -> {
			List<ChangeBatch.TransactionChange> transactions = jdbc
				.sql("SELECT * FROM transaction_change WHERE batch_id = :id ORDER BY id")
				.param("id", batchId)
				.query((rs, i) -> new ChangeBatch.TransactionChange(rs.getLong("transaction_id"),
						decision(rs, "before"), decision(rs, "after")))
				.list();
			List<ChangeBatch.PayeeChange> payees = jdbc
				.sql("SELECT payee_id, before, after FROM payee_change WHERE batch_id = :id ORDER BY id")
				.param("id", batchId)
				.query((rs, i) -> {
					long payeeId = rs.getLong("payee_id");
					return new ChangeBatch.PayeeChange(payeeId, fromJson(payeeId, rs.getString("before"), s.at()),
							fromJson(payeeId, rs.getString("after"), s.at()));
				})
				.list();
			List<ChangeBatch.RuleChange> rules = jdbc
				.sql("SELECT rule_id, before, after FROM rule_change WHERE batch_id = :id ORDER BY id")
				.param("id", batchId)
				.query((rs, i) -> {
					long ruleId = rs.getLong("rule_id");
					return new ChangeBatch.RuleChange(ruleId, ruleFromJson(ruleId, rs.getString("before")),
							ruleFromJson(ruleId, rs.getString("after")));
				})
				.list();
			List<ChangeBatch.FactChange> facts = jdbc
				.sql("SELECT transaction_id, before, after FROM transaction_fact_change WHERE batch_id = :id ORDER BY id")
				.param("id", batchId)
				.query((rs, i) -> new ChangeBatch.FactChange(rs.getLong("transaction_id"),
						transactionFromJson(rs.getString("before")), transactionFromJson(rs.getString("after"))))
				.list();
			return new StoredBatch(s.id(), s.at(), s.cause(), s.summary(), s.undoes(), s.undoneBy(), transactions,
					payees, rules, facts);
		});
	}

	@Override
	public List<BatchSummary> laterTouching(long batchId, Collection<Long> transactionIds, Collection<Long> payeeIds,
			Collection<Long> ruleIds) {
		// os ids vem do proprio historico (numeros), entao vao direto na consulta
		String tx = transactionIds.isEmpty() ? "-1"
				: transactionIds.stream().map(String::valueOf).collect(Collectors.joining(","));
		String payees = payeeIds.isEmpty() ? "-1"
				: payeeIds.stream().map(String::valueOf).collect(Collectors.joining(","));
		String rules = ruleIds.isEmpty() ? "-1"
				: ruleIds.stream().map(String::valueOf).collect(Collectors.joining(","));
		return jdbc.sql(SUMMARY_COLUMNS + """
				 WHERE b.id > :id AND (
				    EXISTS (SELECT 1 FROM transaction_change t WHERE t.batch_id = b.id AND t.transaction_id IN (%s))
				    OR EXISTS (SELECT 1 FROM payee_change p WHERE p.batch_id = b.id AND p.payee_id IN (%s))
				    OR EXISTS (SELECT 1 FROM rule_change r WHERE r.batch_id = b.id AND r.rule_id IN (%s)))
				ORDER BY b.id DESC""".formatted(tx, payees, rules))
			.param("id", batchId)
			.query((rs, i) -> summary(rs))
			.list();
	}

	private static BatchSummary summary(ResultSet rs) throws SQLException {
		long undoes = rs.getLong("undoes_batch_id");
		Long undoesId = rs.wasNull() ? null : undoes;
		long undoneBy = rs.getLong("undone_by");
		Long undoneById = rs.wasNull() ? null : undoneBy;
		return new BatchSummary(rs.getLong("id"), Instant.parse(rs.getString("at")),
				ChangeCause.valueOf(rs.getString("cause")), rs.getString("summary"), rs.getInt("tx_count"),
				rs.getInt("payee_count"), rs.getInt("rule_count"), undoesId, undoneById);
	}

	private static TransactionDecision decision(ResultSet rs, String when) throws SQLException {
		long category = rs.getLong("category_id_" + when);
		Long categoryId = rs.wasNull() ? null : category;
		String source = rs.getString("source_" + when);
		return new TransactionDecision(categoryId, source == null ? null : CategorySource.valueOf(source),
				rs.getInt("extraordinary_" + when) == 1, rs.getString("title_" + when), rs.getString("note_" + when));
	}

	private String toJson(Transaction transaction) {
		return transaction == null ? null : json.writeValueAsString(TransactionSnapshot.of(transaction));
	}

	private Transaction transactionFromJson(String text) {
		return text == null ? null : json.readValue(text, TransactionSnapshot.class).toDomain();
	}

	private String toJson(Payee payee) {
		return payee == null ? null : json.writeValueAsString(PayeeSnapshot.of(payee));
	}

	private String toJson(Rule rule) {
		return rule == null ? null : json.writeValueAsString(RuleSnapshot.of(rule));
	}

	private Rule ruleFromJson(long ruleId, String text) {
		return text == null ? null : json.readValue(text, RuleSnapshot.class).toDomain(ruleId);
	}

	/**
	 * Remonta a fotografia; sem data de criacao (fotografias antigas), usa a do lote. As
	 * fotografias de antes da V14 trazem as regras do favorecido: ficam de fora (ADR-0012).
	 */
	private Payee fromJson(long payeeId, String text, Instant batchAt) {
		if (text == null) {
			return null;
		}
		PayeeSnapshot s = json.readValue(text, PayeeSnapshot.class);
		Instant createdAt = s.createdAt() != null ? s.createdAt() : batchAt;
		return Payee.reconstruct(payeeId, s.nickname(), s.defaultCategoryId(), s.self(), s.aliases(), createdAt,
				batchAt);
	}

	/** A fotografia completa de uma transacao (fatos e decisoes), como fica no historico. */
	record TransactionSnapshot(long id, long statementId, int sequence, LocalDate date, LocalDate purchaseDate,
			TransactionKind kind, String description, String counterparty, String documentNumber, BigDecimal amount,
			Long categoryId, CategorySource categorySource, boolean extraordinary, String note, String title,
			String rawText, Instant createdAt) {

		static TransactionSnapshot of(Transaction t) {
			return new TransactionSnapshot(t.id(), t.statementId(), t.sequence(), t.date(), t.purchaseDate(), t.kind(),
					t.description(), t.counterparty(), t.documentNumber(), t.amount(), t.categoryId(), t.categorySource(),
					t.extraordinary(), t.note(), t.title(), t.rawText(), t.createdAt());
		}

		Transaction toDomain() {
			return Transaction.reconstruct(id, statementId, sequence, date, purchaseDate, kind, description,
					counterparty, documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText,
					createdAt);
		}
	}

	/** A fotografia do cadastro de um favorecido, como fica no historico. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record PayeeSnapshot(String nickname, Long defaultCategoryId, boolean self, List<String> aliases,
			Instant createdAt) {

		static PayeeSnapshot of(Payee payee) {
			return new PayeeSnapshot(payee.nickname(), payee.defaultCategoryId(), payee.self(),
					List.copyOf(payee.aliases()), payee.createdAt());
		}
	}

	/** A fotografia de uma regra (com a prioridade), como fica no historico. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record RuleSnapshot(int priority, boolean enabled, Long payeeId, TextMatch.Op counterpartyOp,
			String counterpartyText, TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds,
			Rule.Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax,
			String title, Long categoryId, boolean extraordinary) {

		static RuleSnapshot of(Rule r) {
			TextMatch c = r.counterparty();
			TextMatch d = r.description();
			return new RuleSnapshot(r.priority(), r.enabled(), r.payeeId(), c == null ? null : c.op(),
					c == null ? null : c.text(), d == null ? null : d.op(), d == null ? null : d.text(), r.kinds(),
					r.direction(), r.amountMin(), r.amountMax(), r.dayMin(), r.dayMax(), r.title(), r.categoryId(),
					r.extraordinary());
		}

		Rule toDomain(long id) {
			return new Rule(id, priority, enabled, payeeId, TextMatch.of(counterpartyOp, counterpartyText),
					TextMatch.of(descriptionOp, descriptionText), kinds, direction, amountMin, amountMax, dayMin,
					dayMax, title, categoryId, extraordinary);
		}
	}
}
