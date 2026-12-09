package dev.financas.ledger.application.balance;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import dev.financas.ledger.domain.balance.BalanceAssertion;

/** Port das âncoras de saldo. Uma por conta e dia: a mais nova substitui. */
public interface BalanceAssertionRepository {

	/** As âncoras da conta, por data. */
	List<BalanceAssertion> findByAccount(long accountId);

	/** As âncoras destas contas, por data, numa leitura só (#565, etapa 2); a conta sem âncora fica de fora. */
	Map<Long, List<BalanceAssertion>> findByAccounts(Collection<Long> accountIds);

	/** Grava a âncora; se a conta já tem uma no dia, ela é substituída. */
	void save(BalanceAssertion assertion);
}
