package dev.financas.ledger.domain.balance;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Cobertura de uma conta (ADR-0014, item 11): de quando a quando ela tem lançamentos conferidos.
 * Cada âncora que bate cobre o seu dia; duas âncoras consecutivas que batem cobrem o intervalo
 * entre elas. Uma que não bate interrompe a cobertura.
 *
 * O saldo de abertura é calculado pela primeira âncora (o {@code pad}): se ela bate, o que vem
 * antes dela, desde o início dos dados da conta, também está conferido (ADR-0019).
 */
public final class Coverage {

	private Coverage() {
	}

	/** Os intervalos cobertos, em ordem, a partir das conferências de uma conta. */
	public static List<DateRange> of(List<BalanceCheck> checks) {
		return of(checks, null);
	}

	/**
	 * Como {@link #of(List)}, estendendo a primeira faixa até o início dos dados quando a primeira
	 * âncora bate.
	 *
	 * @param start o primeiro dia com lançamento na conta (o da abertura); nulo se não há
	 */
	// Identidade de propósito: é a primeira conferência da lista ordenada, pelo objeto.
	@SuppressWarnings("ReferenceEquality")
	public static List<DateRange> of(List<BalanceCheck> checks, LocalDate start) {
		if (checks.stream().map(check -> check.assertion().accountId()).distinct().count() > 1) {
			throw new IllegalArgumentException("A cobertura é de uma conta só");
		}
		List<BalanceCheck> sorted = checks.stream()
			.sorted(Comparator.comparing(check -> check.assertion().date()))
			.toList();
		List<DateRange> ranges = new ArrayList<>();
		DateRange current = null;
		for (BalanceCheck check : sorted) {
			LocalDate date = check.assertion().date();
			if (!check.matches()) {
				if (current != null) {
					ranges.add(current);
				}
				current = null;
			}
			else if (current != null) {
				current = new DateRange(current.from(), date);
			}
			else {
				boolean first = check == sorted.getFirst();
				current = new DateRange(first && start != null && start.isBefore(date) ? start : date, date);
			}
		}
		if (current != null) {
			ranges.add(current);
		}
		return List.copyOf(ranges);
	}

	/** O primeiro dia com lançamento não removido na conta; nulo se não há. */
	public static LocalDate startOfData(long accountId, Collection<Transaction> transactions) {
		return transactions.stream()
			.flatMap(tx -> tx.entries().stream())
			.filter(entry -> entry.account().id() == accountId && entry.status() != EntryStatus.REMOVED)
			.map(Entry::postedOn)
			.min(LocalDate::compareTo)
			.orElse(null);
	}
}
