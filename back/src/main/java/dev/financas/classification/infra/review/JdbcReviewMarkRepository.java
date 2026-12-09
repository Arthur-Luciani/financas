package dev.financas.classification.infra.review;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.review.ReviewMarkRepository;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.infra.Chunks;
import dev.financas.history.application.TransactionReads;

/** As marcas de revisão com {@link JdbcClient}, uma linha por transação. */
@Repository
public class JdbcReviewMarkRepository implements ReviewMarkRepository {

	/** As marcas lidas na transação do banco, pelo id da transação (ADR-0053; #565, etapa 8). */
	private static final String KIND = "review_mark";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem o {@link TransactionReads}: toda leitura vai ao banco (os testes de repositório sem Spring). */
	public JdbcReviewMarkRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcReviewMarkRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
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

	/** Pela peça (ADR-0053): a que esta transação do banco já leu não volta a ele. */
	@Override
	public Optional<ReviewMark> findByTransaction(long transactionId) {
		return Optional.ofNullable(reads.readAll(KIND, List.of(transactionId), this::load).get(transactionId));
	}

	/** Direto do banco, sem a peça: o lote (as pendentes de uma alteração) não fica na transação. Por transação. */
	@Override
	public List<ReviewMark> findByTransactions(Collection<Long> transactionIds) {
		if (transactionIds.isEmpty()) {
			return List.of();
		}
		return List.copyOf(load(List.copyOf(new TreeSet<>(transactionIds))).values());
	}

	private Map<Long, ReviewMark> load(List<Long> transactionIds) {
		Map<Long, ReviewMark> found = new LinkedHashMap<>();
		for (List<Long> chunk : Chunks.of(transactionIds)) {
			jdbc.sql("SELECT * FROM review_mark WHERE transaction_id IN (:ids) ORDER BY transaction_id")
				.param("ids", chunk)
				.query((rs, i) -> map(rs))
				.list()
				.forEach(mark -> found.put(mark.transactionId(), mark));
		}
		return found;
	}

	@Override
	public void save(ReviewMark mark) {
		reads.wrote(KIND, List.of(mark.transactionId()));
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
		reads.wrote(KIND, List.of(transactionId));
		jdbc.sql("DELETE FROM review_mark WHERE transaction_id = :id").param("id", transactionId).update();
	}

	private static ReviewMark map(ResultSet rs) throws SQLException {
		return new ReviewMark(rs.getLong("transaction_id"), rs.getLong("decided_with"), rs.getInt("remembered") == 1,
				rs.getInt("by_rule") == 1);
	}
}
