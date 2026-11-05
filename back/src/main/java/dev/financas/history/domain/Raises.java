package dev.financas.history.domain;

import java.util.List;

/**
 * A entidade que dispara eventos de domínio (ADR-0045): o método que muda o estado adiciona o evento concreto à lista, e
 * o repositório que a grava recolhe a lista e a publica. A lista não faz parte da identidade: o {@code equals} e o
 * {@code hashCode} da entidade a ignoram, porque o histórico compara o antes e o depois por {@code equals}.
 */
public interface Raises {

	/** Os eventos que a entidade disparou desde que nasceu ou foi lida (vazia por padrão). */
	List<DomainEvent> events();
}
