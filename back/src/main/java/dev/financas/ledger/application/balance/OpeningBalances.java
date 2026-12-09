package dev.financas.ledger.application.balance;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.Balance;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.balance.OpeningBalance;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O saldo de abertura da conta (ADR-0014, item 8), refeito pela âncora mais antiga: quando ela é
 * gravada e quando uma alteração mexe nos lançamentos da conta ({@link OpeningBalanceOnChangeSetClose}).
 * Precisa estar numa alteração: a troca entra nela.
 */
@Component
public class OpeningBalances {

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final BalanceAssertionRepository anchors;

	public OpeningBalances(AccountRepository accounts, TransactionRepository transactions,
			BalanceAssertionRepository anchors) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.anchors = anchors;
	}

	/**
	 * Refaz a abertura: a atual muda no lugar (mesmo id e mesmos lançamentos), é criada se falta ou
	 * apagada se os lançamentos já batem com a âncora. Sem âncora, nada. Se a conta tem mais de uma
	 * abertura (o desfazer de uma alteração que a apagou, depois de outro que a criou, a traz de volta sem a
	 * marca, que é uma por conta), fica uma só: a marcada.
	 */
	public void refresh(Account account) {
		refresh(account, anchors.findByAccount(account.id()));
	}

	/**
	 * Refaz a abertura das contas (o fim de uma alteração, {@link OpeningBalanceOnChangeSetClose}): as âncoras de
	 * todas numa leitura só (#565, etapa 2); a conta sem âncora para aí, sem ler mais nada.
	 */
	public void refresh(Collection<Long> accountIds) {
		if (accountIds.isEmpty()) {
			return;
		}
		Map<Long, List<BalanceAssertion>> anchored = anchors.findByAccounts(accountIds);
		if (anchored.isEmpty()) {
			return;
		}
		// só as contas com âncora, uma a uma: o mais comum é uma só
		anchored.forEach((accountId, all) -> accounts.findById(accountId).ifPresent(account -> refresh(account, all)));
	}

	/** Refaz a abertura da conta pelas âncoras dela (por data). */
	private void refresh(Account account, List<BalanceAssertion> all) {
		if (all.isEmpty()) {
			return;
		}
		List<Transaction> marked = transactions.findOpeningBalances(account.id());
		Set<Long> markedIds = marked.stream().map(Transaction::id).collect(Collectors.toSet());
		// só as candidatas a abertura vêm inteiras; o resto da conta entra pela soma e pelo primeiro dia, no banco
		List<Transaction> openings = Stream
			.concat(marked.stream(),
					transactions.findOpeningCandidates(account.id())
						.stream()
						.filter(tx -> !markedIds.contains(tx.id()) && OpeningBalance.isOpening(tx)))
			.toList();
		Set<Long> openingIds = openings.stream().map(Transaction::id).collect(Collectors.toSet());
		BalanceAssertion anchor = all.getFirst();
		BigDecimal computed = transactions.balance(account.id(), anchor.date(), BalanceMode.POSTED)
			.subtract(Balance.of(account.id(), openings, anchor.date(), BalanceMode.POSTED));
		Optional<Transaction> next = OpeningBalance.forAnchor(account, anchor, computed,
				transactions.firstPostedOnExcept(account.id(), openingIds),
				accounts.findSystem(SystemAccount.OPENING_BALANCE));
		Optional<Transaction> current = openings.stream().findFirst();
		openings.stream().skip(1).forEach(extra -> transactions.delete(extra.id()));
		if (next.isEmpty()) {
			current.ifPresent(opening -> transactions.delete(opening.id()));
		}
		else if (current.isEmpty()) {
			transactions.saveOpeningBalance(account.id(), next.get());
		}
		else if (!markedIds.contains(current.get().id()) || !sameOpening(current.get(), next.get())) {
			transactions.saveOpeningBalance(account.id(), OpeningBalance.inPlaceOf(current.get(), next.get()));
		}
	}

	/** Mesma data e mesmo valor: a abertura atual continua valendo. */
	private static boolean sameOpening(Transaction current, Transaction next) {
		return current.date().equals(next.date()) && current.factsTotal().compareTo(next.factsTotal()) == 0;
	}
}
