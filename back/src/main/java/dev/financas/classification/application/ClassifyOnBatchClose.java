package dev.financas.classification.application;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import dev.financas.history.application.BatchClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A classificação ao fim de cada lote (ADR-0017), antes de ele ser gravado (o que ela grava entra no
 * mesmo lote):
 *
 * <ol>
 * <li>fora do desfazer, se o lote mexeu no cadastro (favorecido, regra, conta), reaplica tudo;</li>
 * <li>fora do desfazer, classifica as pendentes com <b>lançamento de fato novo</b> (um id de fato que
 * não estava em nenhum "antes" do lote): o lançar à mão e, na R4, a sincronização. Separar e
 * desfazer não criam fatos, então não reclassificam o que o usuário separou;</li>
 * <li>sempre, refaz a resolução gravada das transações tocadas (de todas, se o cadastro mudou).</li>
 * </ol>
 *
 * O desfazer só restaura fotografias: o que a classificação derivou no lote original está nelas.
 */
@Component
public class ClassifyOnBatchClose implements BatchClosing {

	private static final Set<String> CADASTRO = Set.of(ClassificationAggregates.PAYEE, ClassificationAggregates.RULE,
			LedgerAggregates.ACCOUNT);

	private final Reclassifier reclassifier;

	public ClassifyOnBatchClose(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	@Override
	public void closing(OpenBatch batch) {
		boolean cadastroChanged = batch.changes().stream().anyMatch(c -> CADASTRO.contains(c.key().type()));
		Set<Long> touched = new LinkedHashSet<>();
		Set<Long> factsBefore = new HashSet<>();
		for (AggregateChange change : batch.changes()) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION)) {
				touched.add(change.key().id());
				if (change.before() instanceof Transaction before) {
					before.facts().stream().map(Entry::id).forEach(factsBefore::add);
				}
			}
		}
		if (batch.cause() != ChangeCause.UNDO) {
			if (cadastroChanged) {
				touched.addAll(reclassifier.reapply());
			}
			Set<Long> arrived = new LinkedHashSet<>();
			for (AggregateChange change : batch.changes()) {
				if (change.after() instanceof Transaction after && after.isPending()
						&& after.facts().stream().anyMatch(fact -> !factsBefore.contains(fact.id()))) {
					arrived.add(after.id());
				}
			}
			touched.addAll(reclassifier.classifyArrived(arrived));
		}
		reclassifier.refreshResolutions(cadastroChanged ? null : touched);
	}
}
