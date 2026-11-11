package dev.financas.classification.domain.order;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;

/**
 * A busca do email achou o pedido de uma transação (ADR-0045): o nome do pedido reage a ele. Separa achar de dar o
 * nome: a busca externa, que falha e volta, não refaz a alteração do histórico.
 *
 * @param transactionId a transação; nulo até o repositório gravar e preencher
 * @param items         o que foi comprado
 * @param messageId     o {@code Message-ID} do email
 */
public record OrderFound(@Nullable Long transactionId, List<String> items, String messageId) implements DomainEvent {

	public OrderFound {
		items = List.copyOf(items);
	}

	@Override
	public DomainEvent withAggregateId(long id) {
		return new OrderFound(id, items, messageId);
	}
}
