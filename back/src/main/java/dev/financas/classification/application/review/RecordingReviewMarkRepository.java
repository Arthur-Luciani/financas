package dev.financas.classification.application.review;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateChange;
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
		ReviewMark before = before(mark.transactionId());
		delegate.save(mark);
		recorder.changed(key(mark.transactionId()), before, mark);
	}

	@Override
	public void delete(long transactionId) {
		ReviewMark before = before(transactionId);
		delegate.delete(transactionId);
		recorder.changed(key(transactionId), before, null);
	}

	/**
	 * O antes de todas numa leitura só (#565, etapa 4): as que a alteração aberta já tem saem dela, as outras do banco
	 * de uma vez. Só as que têm marca mudam.
	 */
	@Override
	public void deleteAll(Collection<Long> transactionIds) {
		Map<Long, ReviewMark> before = new LinkedHashMap<>();
		List<Long> unknown = new ArrayList<>();
		for (long id : transactionIds) {
			Optional<AggregateChange> open = recorder.openChange(key(id));
			if (open.isPresent()) {
				before.put(id, (ReviewMark) open.get().after());
			}
			else {
				unknown.add(id);
			}
		}
		if (!unknown.isEmpty()) {
			delegate.findByTransactions(unknown).forEach(mark -> before.put(mark.transactionId(), mark));
		}
		before.forEach((id, mark) -> {
			if (mark != null) {
				delegate.delete(id);
				recorder.changed(key(id), mark, null);
			}
		});
	}

	/**
	 * O antes: o último depois que a alteração aberta já tem, ou, se ele ainda não mudou nela, o que está no banco (o
	 * primeiro antes sempre vem do banco, ADR-0016; #565).
	 */
	private ReviewMark before(long id) {
		Optional<AggregateChange> open = recorder.openChange(key(id));
		return open.isPresent() ? (ReviewMark) open.get().after() : delegate.findByTransaction(id).orElse(null);
	}

	private static AggregateKey key(long transactionId) {
		return new AggregateKey(ClassificationAggregates.REVIEW_MARK, transactionId);
	}
}
