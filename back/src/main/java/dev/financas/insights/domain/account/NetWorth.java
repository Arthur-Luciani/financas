package dev.financas.insights.domain.account;

import java.math.BigDecimal;
import java.util.Map;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;

/**
 * Patrimônio = ativos − passivos (ADR-0014, Consequências), só das contas acompanhadas: a conta
 * própria não acompanhada não tem saldo conhecido (ADR-0019).
 *
 * @param assets      a soma dos ativos acompanhados
 * @param liabilities a soma dos passivos acompanhados, positiva (no sinal da classe)
 * @param total       ativos − passivos
 */
public record NetWorth(BigDecimal assets, BigDecimal liabilities, BigDecimal total) {

	/**
	 * Calcula o patrimônio a partir dos saldos das contas.
	 *
	 * @param balances o saldo de cada conta, no sinal do livro
	 */
	public static NetWorth of(Map<Account, BigDecimal> balances) {
		BigDecimal assets = Money.ZERO;
		BigDecimal liabilities = Money.ZERO;
		for (Map.Entry<Account, BigDecimal> balance : balances.entrySet()) {
			Account account = balance.getKey();
			if (!account.ref().isTracked()) {
				continue;
			}
			if (account.klass() == AccountClass.ASSET) {
				assets = assets.add(balance.getValue());
			}
			else if (account.klass() == AccountClass.LIABILITY) {
				liabilities = liabilities.add(AccountClass.LIABILITY.toNormal(balance.getValue()));
			}
		}
		return new NetWorth(assets, liabilities, assets.subtract(liabilities));
	}
}
