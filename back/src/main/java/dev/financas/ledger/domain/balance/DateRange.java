package dev.financas.ledger.domain.balance;

import java.time.LocalDate;
import java.util.Objects;

/** Intervalo fechado de datas. */
public record DateRange(LocalDate from, LocalDate to) {

	public DateRange {
		Objects.requireNonNull(from, "from must not be null");
		Objects.requireNonNull(to, "to must not be null");
		if (to.isBefore(from)) {
			throw new IllegalArgumentException("Intervalo invertido: " + from + " a " + to);
		}
	}
}
