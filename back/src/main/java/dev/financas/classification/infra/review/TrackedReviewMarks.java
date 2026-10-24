package dev.financas.classification.infra.review;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.ledger.application.transaction.TransactionRepository;

/** A marca de revisão no histórico (ADR-0016), pela transação marcada, que tem de existir. */
@Component
public class TrackedReviewMarks implements TrackedAggregate<ReviewMark> {

	private final JdbcReviewMarkRepository marks;

	private final TransactionRepository transactions;

	private final JsonMapper json;

	public TrackedReviewMarks(JdbcReviewMarkRepository marks,
			@Qualifier("jdbcTransactionRepository") TransactionRepository transactions, JsonMapper json) {
		this.marks = marks;
		this.transactions = transactions;
		this.json = json;
	}

	@Override
	public String type() {
		return ClassificationAggregates.REVIEW_MARK;
	}

	@Override
	public Optional<ReviewMark> find(long id) {
		return marks.findByTransaction(id);
	}

	@Override
	public void restore(List<ReviewMark> states, List<Long> removedIds) {
		removedIds.forEach(marks::delete);
		for (ReviewMark state : states) {
			if (transactions.findById(state.transactionId()).isEmpty()) {
				throw new IllegalStateException(
						"A transação " + state.transactionId() + " não existe mais: refaça antes o lote que a criou");
			}
			marks.save(state);
		}
	}

	@Override
	public String toSnapshot(ReviewMark state) {
		return json.writeValueAsString(state);
	}

	@Override
	public ReviewMark fromSnapshot(String snapshot) {
		return json.readValue(snapshot, ReviewMark.class);
	}
}
