package dev.financas.ledger.application.balance;

import java.util.Set;
import java.util.TreeSet;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeSetClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.OpenChangeSet;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O saldo de abertura ao fim de cada alteração: o lançamento numa conta sua (lançar à mão, classificar
 * como transferência, juntar, apagar, desfazer) muda o saldo calculado na data da âncora, e a abertura
 * é refeita na mesma alteração, para o saldo continuar batendo com ela. Desfazer a alteração desfaz também a
 * troca da abertura.
 *
 * Por último: quem age antes no fim da alteração (a classificação) também pode lançar numa conta sua.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class OpeningBalanceOnChangeSetClose implements ChangeSetClosing {

	private final AccountRepository accounts;

	private final OpeningBalances openingBalances;

	public OpeningBalanceOnChangeSetClose(AccountRepository accounts, OpeningBalances openingBalances) {
		this.accounts = accounts;
		this.openingBalances = openingBalances;
	}

	@Override
	public void closing(OpenChangeSet changeSet) {
		Set<Long> touched = new TreeSet<>();
		for (AggregateChange change : changeSet.changes()) {
			if (!change.key().type().equals(LedgerAggregates.TRANSACTION)) {
				continue;
			}
			for (Object state : new Object[] { change.before(), change.after() }) {
				if (state instanceof Transaction tx) {
					tx.entries()
						.stream()
						.map(Entry::account)
						.filter(AccountRef::isTracked)
						.map(AccountRef::id)
						.forEach(touched::add);
				}
			}
		}
		for (long accountId : touched) {
			accounts.findById(accountId).ifPresent(openingBalances::refresh);
		}
	}
}
