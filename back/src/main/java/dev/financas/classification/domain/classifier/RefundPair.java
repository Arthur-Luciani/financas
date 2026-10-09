package dev.financas.classification.domain.classifier;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Uma devolução e a saída que ela anula (ADR-0014, item 6): juntadas, viram um estorno, fora do Mês.
 */
public record RefundPair(Transaction original, Transaction refund) {

	/**
	 * As duas numa transação só ({@code AUTO}), com o id da devolução (a que acabou de chegar; a
	 * original deixa de existir) e a data da original. Se o app já tinha classificado a original, a
	 * classificação sai antes: o estorno não tem contrapartida.
	 */
	public Transaction joined(Account suspense) {
		Transaction base = original.isPending() ? original : original.unclassify(suspense);
		return refund.join(base, ClassificationSource.AUTO);
	}
}
