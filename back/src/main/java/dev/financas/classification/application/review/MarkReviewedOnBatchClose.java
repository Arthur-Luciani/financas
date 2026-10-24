package dev.financas.classification.application.review;

import java.util.Optional;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.history.application.BatchClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A marca das que saem junto (ADR-0033, item 4): no lote em que a revisão marcou a escolhida, toda
 * transação que estava pendente antes do lote e não está mais saiu junto com ela. Depois da classificação
 * do fim do lote, que é quem as tira da fila; o que grava entra no mesmo lote, e o desfazer apaga.
 */
@Component
@Order(1)
public class MarkReviewedOnBatchClose implements BatchClosing {

	private final ReviewMarkRepository marks;

	private final TransactionRepository transactions;

	public MarkReviewedOnBatchClose(ReviewMarkRepository marks, TransactionRepository transactions) {
		this.marks = marks;
		this.transactions = transactions;
	}

	@Override
	public void closing(OpenBatch batch) {
		if (batch.cause() == ChangeCause.UNDO) {
			return;
		}
		Optional<ReviewMark> chosen = chosenIn(batch);
		if (chosen.isEmpty()) {
			return;
		}
		for (AggregateChange change : batch.changes()) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION) && change.before() instanceof Transaction before
					&& before.isPending() && change.key().id() != chosen.get().transactionId()
					&& transactions.findById(change.key().id()).filter(tx -> !tx.isPending()).isPresent()) {
				marks.save(chosen.get().along(change.key().id()));
			}
		}
	}

	/** A marca da escolhida que o lote criou ou trocou; vazio se o lote não é uma decisão da revisão. */
	private static Optional<ReviewMark> chosenIn(OpenBatch batch) {
		return batch.changes()
			.stream()
			.filter(change -> change.key().type().equals(ClassificationAggregates.REVIEW_MARK))
			.map(AggregateChange::after)
			.filter(after -> after instanceof ReviewMark mark && mark.isChosen())
			.map(ReviewMark.class::cast)
			.findFirst();
	}
}
