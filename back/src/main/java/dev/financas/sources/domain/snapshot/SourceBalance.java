package dev.financas.sources.domain.snapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.ledger.domain.Money;

/** "No fim deste dia, o saldo era este", segundo a fonte: a âncora que a sincronização grava. */
public record SourceBalance(LocalDate date, BigDecimal balance) {

	public SourceBalance {
		Objects.requireNonNull(date, "date must not be null");
		balance = Money.of(balance);
	}
}
