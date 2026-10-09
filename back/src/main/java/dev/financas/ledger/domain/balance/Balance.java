package dev.financas.ledger.domain.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O saldo de uma conta é sempre calculado pelos lançamentos (ADR-0014, item 8), no sinal do
 * livro; {@link dev.financas.ledger.domain.account.AccountClass#toNormal} o mostra no sinal da
 * classe.
 */
public final class Balance {

	private Balance() {
	}

	/** O saldo da conta no fim do dia {@code date}: cada lançamento conta na sua data na conta. */
	public static BigDecimal of(long accountId, Collection<Transaction> transactions, LocalDate date, BalanceMode mode) {
		return transactions.stream()
			.flatMap(tx -> tx.entries().stream())
			.filter(entry -> entry.account().id() == accountId)
			.filter(entry -> !entry.postedOn().isAfter(date))
			.filter(entry -> counts(entry, mode))
			.map(Entry::amount)
			.reduce(Money.ZERO, BigDecimal::add);
	}

	private static boolean counts(Entry entry, BalanceMode mode) {
		return switch (entry.status()) {
			case POSTED -> true;
			case PENDING -> mode == BalanceMode.WITH_PENDING;
			case REMOVED -> false;
		};
	}
}
