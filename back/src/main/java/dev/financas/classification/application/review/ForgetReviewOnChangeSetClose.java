package dev.financas.classification.application.review;

import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeSetClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A transação que volta para a fila perde a marca de revisão (ADR-0033, item 4): a revisão que a tirou
 * não vale mais, e ela só volta a "Revisadas" por uma nova decisão. Depois da classificação do fim da alteração,
 * que decide quem fica pendente; o que apaga entra na mesma alteração. O desfazer só restaura.
 */
@Component
@Order(1)
public class ForgetReviewOnChangeSetClose implements ChangeSetClosing {

	private final ReviewMarkRepository marks;

	public ForgetReviewOnChangeSetClose(ReviewMarkRepository marks) {
		this.marks = marks;
	}

	/**
	 * As pendentes saem do último depois de cada transação na alteração (relido do banco ao gravar), e as marcas delas
	 * numa leitura só (#565, etapa 4).
	 */
	@Override
	public void closing(OpenChangeSet changeSet) {
		if (changeSet.cause() == ChangeCause.UNDO) {
			return;
		}
		List<Long> pending = new ArrayList<>();
		for (AggregateChange change : changeSet.changes()) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION) && change.after() instanceof Transaction tx
					&& tx.isPending()) {
				pending.add(change.key().id());
			}
		}
		if (!pending.isEmpty()) {
			marks.deleteAll(pending);
		}
	}
}
