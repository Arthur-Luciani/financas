package dev.financas.classification.application.review;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeSetClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.transaction.TransactionRepository;

/**
 * A transação que volta para a fila perde a marca de revisão (ADR-0033, item 4): a revisão que a tirou
 * não vale mais, e ela só volta a "Revisadas" por uma nova decisão. Depois da classificação do fim da alteração,
 * que decide quem fica pendente; o que apaga entra na mesma alteração. O desfazer só restaura.
 */
@Component
@Order(1)
public class ForgetReviewOnChangeSetClose implements ChangeSetClosing {

	private final ReviewMarkRepository marks;

	private final TransactionRepository transactions;

	public ForgetReviewOnChangeSetClose(ReviewMarkRepository marks, TransactionRepository transactions) {
		this.marks = marks;
		this.transactions = transactions;
	}

	@Override
	public void closing(OpenChangeSet changeSet) {
		if (changeSet.cause() == ChangeCause.UNDO) {
			return;
		}
		for (AggregateChange change : changeSet.changes()) {
			long id = change.key().id();
			if (change.key().type().equals(LedgerAggregates.TRANSACTION)
					&& transactions.findById(id).filter(tx -> tx.isPending()).isPresent()
					&& marks.findByTransaction(id).isPresent()) {
				marks.delete(id);
			}
		}
	}
}
