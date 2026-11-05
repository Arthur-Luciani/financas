package dev.financas.classification.domain.order;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;

/**
 * O "desde" do email recuou, ou o email foi configurado pela primeira vez (ADR-0045): as saídas do período que ficou
 * de fora são buscadas. Só a tela Sistema o publica.
 *
 * @param before o "desde" de antes; nulo se não havia email configurado
 * @param after  o "desde" de agora
 */
public record EmailSinceMovedBack(@Nullable LocalDate before, LocalDate after) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long id) {
		return this;
	}
}
