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

	private OpeningBalance() {
	}

	/**
	 * A transação de abertura da conta para a âncora, datada no primeiro dia em que a conta tem
	 * lançamento (ou no da âncora, se for antes), ou no dia em que o Cofre passou a acompanhá-la
	 * ({@code openedOn}, o início do histórico) se ele vem antes; nunca depois do encerramento.
	 *
	 * @param transactions as transações da conta <b>sem</b> a abertura atual, se houver: quem
	 *                     chama sabe qual é, e a substitui pelo resultado (ou a apaga, se vazio)
	 * @return vazio se os lançamentos já batem com a âncora: a conta não precisa de abertura
	 */
	public static Optional<Transaction> forAnchor(Account account, BalanceAssertion anchor,
			Collection<Transaction> transactions, Account openingAccount) {
		Optional<LocalDate> first = transactions.stream()
			.flatMap(tx -> tx.entries().stream())
			.filter(entry -> entry.account().id() == anchor.accountId())
			.filter(entry -> entry.status() != EntryStatus.REMOVED)
			.map(Entry::postedOn)
			.min(LocalDate::compareTo);
		return forAnchor(account, anchor, BalanceCheck.of(anchor, transactions).computed(), first, openingAccount);
	}

	/**
	 * Como {@link #forAnchor(Account, BalanceAssertion, Collection, Account)}, com o que os lançamentos dão já somado
	 * (#558): sem trazer as transações da conta, que crescem com o histórico.
	 *
	 * @param computed o saldo efetivado da conta na data da âncora, sem a abertura atual
	 * @param first    o primeiro dia com lançamento não removido na conta, sem a abertura atual; vazio se não há
	 */
	public static Optional<Transaction> forAnchor(Account account, BalanceAssertion anchor, BigDecimal computed,
			Optional<LocalDate> first, Account openingAccount) {
		openingAccount.requireSystem(SystemAccount.OPENING_BALANCE);
		if (!Objects.equals(account.id(), anchor.accountId())) {
			throw new IllegalArgumentException("A âncora é de outra conta");
		}
		BigDecimal difference = new BalanceCheck(anchor, computed).difference();
		if (difference.signum() == 0) {
			return Optional.empty();
		}
		LocalDate date = first.filter(day -> day.isBefore(anchor.date())).orElse(anchor.date());
		// a conta acompanhada desde uma data (o início do histórico): o saldo de abertura é o desse dia
		if (account.openedOn() != null && account.openedOn().isBefore(date)) {
			date = account.openedOn();
		}
		if (account.closedOn() != null && date.isAfter(account.closedOn())) {
			date = account.closedOn();
		}
		String description = SystemAccount.OPENING_BALANCE.label();
		Entry fact = Entry.fact(account, difference, date, EntryStatus.POSTED, null, description, null);
		Entry counter = Entry.counter(openingAccount.ref(), difference.negate(), date, EntryStatus.POSTED);
		return Optional
			.of(new Transaction(null, date, List.of(fact, counter), null, null, false, ClassificationSource.AUTO));
	}

	/**
	 * A abertura nova no lugar da atual: o mesmo id e os mesmos lançamentos, com a data e os valores
	 * da nova. O histórico vê uma mudança, não um apagar e criar, e o fato dela é revisado como os da
	 * fonte (o desfazer não o leva de volta: a abertura é refeita pela âncora).
	 */
	public static Transaction inPlaceOf(Transaction current, Transaction next) {
		requireOpening(current);
		requireOpening(next);
		Entry fact = next.facts().getFirst().withId(current.facts().getFirst().id());
		Entry counter = next.counters().getFirst().withId(current.counters().getFirst().id());
		return new Transaction(current.id(), next.date(), List.of(fact, counter), null, null, false,
				ClassificationSource.AUTO);
	}

	/**
	 * É uma abertura feita pelo app? Pela forma: automática, um fato e uma contrapartida em "Saldo
	 * inicial". A transação que o usuário classificou como saldo inicial é manual e não é abertura.
	 */
	public static boolean isOpening(Transaction tx) {
		return tx.source() == ClassificationSource.AUTO && tx.facts().size() == 1 && tx.counters().size() == 1
				&& tx.counters().getFirst().account().isSystem(SystemAccount.OPENING_BALANCE);
	}

	private static void requireOpening(Transaction tx) {
		if (!isOpening(tx)) {
			throw new IllegalArgumentException("A transação " + tx.id() + " não é um saldo de abertura");
		}
	}
}
