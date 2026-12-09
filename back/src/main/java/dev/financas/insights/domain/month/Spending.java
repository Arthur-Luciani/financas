package dev.financas.insights.domain.month;

import java.math.BigDecimal;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/** O gasto de uma transação, pela mesma regra do Mês ({@link MonthSummary}). */
public final class Spending {

	private Spending() {
	}

	/**
	 * O que a transação gasta (positivo): as contrapartidas em despesa (o reembolso abate) e a saída
	 * ainda em "A classificar". Lançamento removido não conta.
	 */
	public static BigDecimal of(Transaction tx) {
		BigDecimal spent = Money.ZERO;
		for (Entry counter : tx.counters()) {
			if (counter.status() != EntryStatus.REMOVED && counts(counter.account(), counter.amount())) {
				spent = spent.add(counter.amount());
			}
		}
		return spent;
	}

	/**
	 * A contrapartida (não removida) nessa conta, com esse valor, entra no gasto? A que está em despesa (o reembolso
	 * abate) e a saída ainda em "A classificar".
	 */
	public static boolean counts(AccountRef account, BigDecimal amount) {
		boolean suspenseOutflow = account.isSystem(SystemAccount.SUSPENSE) && amount.signum() > 0;
		return suspenseOutflow || account.klass() == AccountClass.EXPENSE;
	}
}
