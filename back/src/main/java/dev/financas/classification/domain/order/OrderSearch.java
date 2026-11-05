package dev.financas.classification.domain.order;

import java.util.List;
import java.util.Objects;

import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;

/**
 * O resultado da busca do email de uma transação (ADR-0042). Dispara {@link OrderFound} quando o resultado passa a
 * "achou" com um pedido que ele não tinha; a lista de eventos não conta no {@code equals}.
 *
 * @param named  o nome do pedido já foi aplicado à transação (cada resultado é aplicado uma vez)
 * @param events os eventos disparados desde que nasceu ou foi lida; vazia por padrão
 */
public record OrderSearch(long transactionId, SearchOutcome outcome, boolean named, List<DomainEvent> events)
		implements Raises {

	public OrderSearch {
		Objects.requireNonNull(outcome, "outcome must not be null");
		events = events == null ? List.of() : List.copyOf(events);
	}

	/** Sem eventos. */
	public OrderSearch(long transactionId, SearchOutcome outcome, boolean named) {
		this(transactionId, outcome, named, List.of());
	}

	/** A transação que ainda não foi buscada: o primeiro {@link #record} faz dela um resultado. */
	public static OrderSearch of(long transactionId, SearchOutcome outcome) {
		return new OrderSearch(transactionId, new SearchOutcome.Nothing(), false).record(outcome);
	}

	/** O que a transação é, sem os eventos. */
	@Override
	public boolean equals(Object other) {
		return other instanceof OrderSearch that && transactionId == that.transactionId
				&& outcome.equals(that.outcome) && named == that.named;
	}

	@Override
	public int hashCode() {
		return Objects.hash(transactionId, outcome, named);
	}

	/** Guarda o novo resultado; "achou" com um pedido diferente do que havia dispara {@link OrderFound}. */
	public OrderSearch record(SearchOutcome next) {
		if (next instanceof SearchOutcome.Found found && !found.equals(outcome)) {
			List<DomainEvent> all = new java.util.ArrayList<>(events);
			all.add(new OrderFound(transactionId, found.read().order().items(), found.read().messageId()));
			return new OrderSearch(transactionId, next, named, all);
		}
		return new OrderSearch(transactionId, next, named, events);
	}

	/** O nome do pedido foi aplicado. */
	public OrderSearch markNamed() {
		return new OrderSearch(transactionId, outcome, true, events);
	}
}
