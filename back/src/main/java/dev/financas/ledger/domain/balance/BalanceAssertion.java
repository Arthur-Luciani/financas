package dev.financas.ledger.domain.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.ledger.domain.Money;

/**
 * Âncora de saldo: "no fim deste dia, o saldo desta conta era este", segundo uma fonte
 * (ADR-0014, item 8). Confere o saldo calculado; nunca o substitui.
 *
 * @param balance        no sinal do livro (a dívida do cartão é negativa)
 * @param sourceRecordId o registro de origem que informou; nulo se não há
 */
public record BalanceAssertion(long accountId, LocalDate date, BigDecimal balance, Long sourceRecordId) {

	public BalanceAssertion {
		Objects.requireNonNull(date, "date must not be null");
		balance = Money.of(balance);
	}
}
