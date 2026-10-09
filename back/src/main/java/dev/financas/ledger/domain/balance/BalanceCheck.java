package dev.financas.ledger.domain.balance;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Objects;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A conferência de uma âncora: o saldo calculado (efetivado) na data, contra o informado.
 *
 * @param computed o saldo efetivado calculado pelos lançamentos
 */
public record BalanceCheck(BalanceAssertion assertion, BigDecimal computed) {

	public BalanceCheck {
		Objects.requireNonNull(assertion, "assertion must not be null");
		computed = Money.of(computed);
	}

	public static BalanceCheck of(BalanceAssertion assertion, Collection<Transaction> transactions) {
		return new BalanceCheck(assertion,
				Balance.of(assertion.accountId(), transactions, assertion.date(), BalanceMode.POSTED));
	}

	/** Informado − calculado: o que falta nos lançamentos para bater. */
	public BigDecimal difference() {
		return assertion.balance().subtract(computed);
	}

	public boolean matches() {
		return difference().signum() == 0;
	}
}
