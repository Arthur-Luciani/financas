package dev.financas.classification.application.review;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateKey;

/**
 * O repositório de marcas de revisão que os casos de uso recebem: grava pelo de verdade e anota no
 * histórico o antes e o depois (ADR-0016), pela transação marcada. O desfazer da decisão apaga a marca.
 */
@Primary
@Component
public class RecordingReviewMarkRepository implements ReviewMarkRepository {

	private final ReviewMarkRepository delegate;

	private final ChangeRecorder recorder;

	public RecordingReviewMarkRepository(@Qualifier("jdbcReviewMarkRepository") ReviewMarkRepository delegate,
			ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public List<ReviewMark> findAll() {
		return delegate.findAll();
	}

	@Override
	public Optional<ReviewMark> findByTransaction(long transactionId) {
		return delegate.findByTransaction(transactionId);
	}

	@Override
	public List<ReviewMark> findByTransactions(Collection<Long> transactionIds) {
		return delegate.findByTransactions(transactionIds);
	}

	@Override
	public List<ReviewMark> findByDecision(long decidedWith) {
		return delegate.findByDecision(decidedWith);
	}

	@Override
	public void save(ReviewMark mark) {
		ReviewMark before = delegate.findByTransaction(mark.transactionId()).orElse(null);
		delegate.save(mark);
		recorder.changed(key(mark.transactionId()), before, mark);
	}

	@Override
	public void delete(long transactionId) {
		ReviewMark before = delegate.findByTransaction(transactionId).orElse(null);
		delegate.delete(transactionId);
		recorder.changed(key(transactionId), before, null);
	}

	private static AggregateKey key(long transactionId) {
		return new AggregateKey(ClassificationAggregates.REVIEW_MARK, transactionId);
	}
}
