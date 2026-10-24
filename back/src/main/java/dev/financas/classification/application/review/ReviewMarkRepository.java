package dev.financas.classification.application.review;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import dev.financas.classification.domain.review.ReviewMark;

/** Port das marcas de revisão (ADR-0033, item 4), uma por transação. */
public interface ReviewMarkRepository {

	List<ReviewMark> findAll();

	Optional<ReviewMark> findByTransaction(long transactionId);

	/** As marcas destas transações (as sem marca ficam de fora). */
	List<ReviewMark> findByTransactions(Collection<Long> transactionIds);

	/** Grava (cria ou troca) a marca da transação. */
	void save(ReviewMark mark);

	void delete(long transactionId);
}
