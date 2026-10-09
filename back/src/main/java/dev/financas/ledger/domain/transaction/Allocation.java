package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;
import java.util.Objects;

import dev.financas.ledger.domain.account.Account;

/**
 * Uma parte de uma divisão: a conta de contrapartida e o valor, no sinal do livro (num gasto,
 * positivo).
 */
public record Allocation(Account account, BigDecimal amount) {

	public Allocation {
		Objects.requireNonNull(account, "account must not be null");
		Objects.requireNonNull(amount, "amount must not be null");
	}
}
