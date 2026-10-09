package dev.financas.ledger.domain.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Saldo de abertura (o {@code pad} do Beancount, ADR-0014, item 8): a transação contra "Saldo
 * inicial" que faz o saldo calculado bater com a primeira âncora, para a conta ter saldo absoluto
 * mesmo começando no meio da vida.
 */
public final class OpeningBalance {

	private static final String DESCRIPTION = SystemAccount.OPENING_BALANCE.label();

	private OpeningBalance() {
	}

	/**
	 * A transação de abertura da conta para a âncora, datada no primeiro dia em que a conta tem
	 * lançamento (ou no da âncora, se for antes). Uma abertura que já exista entre as transações é
	 * ignorada no cálculo: o resultado é a abertura como deve ser, para substituí-la.
	 *
	 * @return vazio se os lançamentos já batem com a âncora
	 */
	public static Optional<Transaction> forAnchor(Account account, BalanceAssertion anchor,
			Collection<Transaction> transactions, Account openingAccount) {
		if (!openingAccount.isSystem(SystemAccount.OPENING_BALANCE)) {
			throw new IllegalArgumentException("Esperada a conta \"" + DESCRIPTION + "\"");
		}
		if (!Objects.equals(account.id(), anchor.accountId())) {
			throw new IllegalArgumentException("A âncora é de outra conta");
		}
		List<Transaction> withoutOpening = transactions.stream().filter(tx -> !isOpening(tx)).toList();
		BigDecimal difference = BalanceCheck.of(anchor, withoutOpening).difference();
		if (difference.signum() == 0) {
			return Optional.empty();
		}
		LocalDate date = withoutOpening.stream()
			.flatMap(tx -> tx.entries().stream())
			.filter(entry -> entry.account().id() == anchor.accountId())
			.map(Entry::postedOn)
			.filter(day -> day.isBefore(anchor.date()))
			.min(LocalDate::compareTo)
			.orElse(anchor.date());
		Entry fact = Entry.fact(account, difference, date, EntryStatus.POSTED, null, DESCRIPTION, null);
		Entry counter = Entry.counter(openingAccount.ref(), difference.negate(), date, EntryStatus.POSTED);
		return Optional
			.of(new Transaction(null, date, List.of(fact, counter), null, null, false, ClassificationSource.AUTO));
	}

	private static boolean isOpening(Transaction tx) {
		return tx.entries().stream().anyMatch(entry -> entry.account().isSystem(SystemAccount.OPENING_BALANCE));
	}
}
