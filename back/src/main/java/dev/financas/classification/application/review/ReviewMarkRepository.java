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

	/** As marcas da mesma decisão da revisão: as que apontam para a escolhida {@code decidedWith}, ela inclusive. */
	List<ReviewMark> findByDecision(long decidedWith);

	/** Grava (cria ou troca) a marca da transação. */
	void save(ReviewMark mark);

	void delete(long transactionId);

	/** Apaga as marcas destas transações (as sem marca ficam como estão). */
	default void deleteAll(Collection<Long> transactionIds) {
		findByTransactions(transactionIds).forEach(mark -> delete(mark.transactionId()));
	}
}
