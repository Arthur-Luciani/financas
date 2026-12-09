package dev.financas.classification.infra.review;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.history.application.TrackedAggregate;

/**
 * A marca de revisão no histórico (ADR-0016), pela transação marcada. A marca não exige a transação
 * (V8): a de uma transação juntada fica parada até o desfazer recriá-la.
 */
@Component
public class TrackedReviewMarks implements TrackedAggregate<ReviewMark> {

	private final JdbcReviewMarkRepository marks;

	private final JsonMapper json;

	public TrackedReviewMarks(JdbcReviewMarkRepository marks, JsonMapper json) {
		this.marks = marks;
		this.json = json;
	}

	@Override
	public String type() {
		return ClassificationAggregates.REVIEW_MARK;
	}

	@Override
	public Map<Long, ReviewMark> findByIds(Collection<Long> ids) {
		Map<Long, ReviewMark> found = new HashMap<>();
		marks.findByTransactions(ids).forEach(mark -> found.put(mark.transactionId(), mark));
		return found;
	}

	@Override
	public void restore(List<ReviewMark> states, List<Long> removedIds) {
		removedIds.forEach(marks::delete);
		states.forEach(marks::save);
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
