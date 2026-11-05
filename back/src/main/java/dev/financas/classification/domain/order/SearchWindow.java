package dev.financas.classification.domain.order;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;

/**
 * A janela da busca de pedidos: o "desde" a partir do qual os gastos são buscados (ADR-0042). Dispara
 * {@link EmailSinceMovedBack} quando o "desde" recua ou quando o email passa a estar configurado; avançar não dispara,
 * porque nada novo entra na janela. A lista de eventos não conta no {@code equals}.
 *
 * @param since  o "desde"; nulo se o email não está configurado
 * @param events os eventos disparados; vazia por padrão
 */
public record SearchWindow(@Nullable LocalDate since, List<DomainEvent> events) implements Raises {

	public SearchWindow {
		events = events == null ? List.of() : List.copyOf(events);
	}

	/** Sem eventos. */
	public SearchWindow(@Nullable LocalDate since) {
		this(since, List.of());
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof SearchWindow that && Objects.equals(since, that.since);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(since);
	}

	/** A janela com o novo "desde". */
	public SearchWindow moveTo(LocalDate after) {
		Objects.requireNonNull(after, "after must not be null");
		if (since == null || after.isBefore(since)) {
			return new SearchWindow(after, List.of(new EmailSinceMovedBack(since, after)));
		}
		return new SearchWindow(after, events);
	}
}
