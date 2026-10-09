package dev.financas.ledger.domain.balance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Cobertura de uma conta (ADR-0014, item 11): de quando a quando ela tem lançamentos conferidos.
 * Cada âncora que bate cobre o seu dia; duas âncoras consecutivas que batem cobrem o intervalo
 * entre elas. Uma que não bate interrompe a cobertura.
 */
public final class Coverage {

	private Coverage() {
	}

	/** Os intervalos cobertos, em ordem, a partir das conferências de uma conta. */
	public static List<DateRange> of(List<BalanceCheck> checks) {
		if (checks.stream().map(check -> check.assertion().accountId()).distinct().count() > 1) {
			throw new IllegalArgumentException("A cobertura é de uma conta só");
		}
		List<BalanceCheck> sorted = checks.stream()
			.sorted(Comparator.comparing(check -> check.assertion().date()))
			.toList();
		List<DateRange> ranges = new ArrayList<>();
		DateRange current = null;
		for (BalanceCheck check : sorted) {
			if (!check.matches()) {
				if (current != null) {
					ranges.add(current);
				}
				current = null;
			}
			else {
				current = new DateRange(current == null ? check.assertion().date() : current.from(),
						check.assertion().date());
			}
		}
		if (current != null) {
			ranges.add(current);
		}
		return List.copyOf(ranges);
	}
}
