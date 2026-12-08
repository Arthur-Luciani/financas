package dev.financas.classification.infra.review;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.review.ReviewMarkRepository;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.infra.Chunks;

/** As marcas de revisão com {@link JdbcClient}, uma linha por transação. */
@Repository
public class JdbcReviewMarkRepository implements ReviewMarkRepository {

	private final JdbcClient jdbc;

	public JdbcReviewMarkRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<ReviewMark> findAll() {
		return jdbc.sql("SELECT * FROM review_mark ORDER BY transaction_id").query((rs, i) -> map(rs)).list();
	}

	@Override
	public List<ReviewMark> findByDecision(long decidedWith) {
		return jdbc.sql("SELECT * FROM review_mark WHERE decided_with = :with ORDER BY transaction_id")
			.param("with", decidedWith)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public Optional<ReviewMark> findByTransaction(long transactionId) {
		return jdbc.sql("SELECT * FROM review_mark WHERE transaction_id = :id")
			.param("id", transactionId)
			.query((rs, i) -> map(rs))
			.optional();
	}

	@Override
	public List<ReviewMark> findByTransactions(Collection<Long> transactionIds) {
		if (transactionIds.isEmpty()) {
			return List.of();
		}
		List<ReviewMark> found = new ArrayList<>();
		for (List<Long> chunk : Chunks.of(new TreeSet<>(transactionIds))) {
			found.addAll(jdbc.sql("SELECT * FROM review_mark WHERE transaction_id IN (:ids) ORDER BY transaction_id")
				.param("ids", chunk)
				.query((rs, i) -> map(rs))
				.list());
		}
		return found;
	}

	@Override
	public void save(ReviewMark mark) {
		jdbc.sql("""
				INSERT INTO review_mark (transaction_id, decided_with, remembered, by_rule)
					VALUES (:id, :decidedWith, :remembered, :byRule)
				ON CONFLICT (transaction_id) DO UPDATE
				SET decided_with = excluded.decided_with, remembered = excluded.remembered,
						by_rule = excluded.by_rule""")
			.param("id", mark.transactionId())
			.param("decidedWith", mark.decidedWith())
			.param("remembered", mark.remembered() ? 1 : 0)
			.param("byRule", mark.byRule() ? 1 : 0)
			.update();
	}

	@Override
	public void delete(long transactionId) {
		jdbc.sql("DELETE FROM review_mark WHERE transaction_id = :id").param("id", transactionId).update();
	}

	private static ReviewMark map(ResultSet rs) throws SQLException {
		return new ReviewMark(rs.getLong("transaction_id"), rs.getLong("decided_with"), rs.getInt("remembered") == 1,
				rs.getInt("by_rule") == 1);
	}
}
