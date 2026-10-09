package dev.financas.ledger.application.balance;

import java.util.List;

import dev.financas.ledger.domain.balance.BalanceAssertion;

/** Port das âncoras de saldo. Uma por conta e dia: a mais nova substitui. */
public interface BalanceAssertionRepository {

	/** As âncoras da conta, por data. */
	List<BalanceAssertion> findByAccount(long accountId);

	/** Grava a âncora; se a conta já tem uma no dia, ela é substituída. */
	void save(BalanceAssertion assertion);
}
