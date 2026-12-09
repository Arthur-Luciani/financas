package dev.financas.classification.application.order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.ReadOrder;

/**
 * O resultado da busca por transação (port). Fato externo: não passa por alteração. {@link #save} publica os eventos do
 * resultado (ADR-0045), dentro da transação do caso de uso.
 */
public interface OrderSearchRepository {

	/** O resultado guardado da transação, se ela já foi buscada. */
	Optional<OrderSearch> findByTransactionId(long transactionId);

	/** Os resultados guardados dessas transações, por transação (o desempate, #565); a não buscada não entra. */
	java.util.Map<Long, OrderSearch> findByTransactionIds(java.util.Collection<Long> transactionIds);

	/** Das transações dadas, as que já foram buscadas (a busca de um período numa consulta só, #565). */
	java.util.Set<Long> searchedAmong(java.util.Collection<Long> transactionIds);

	/** A transação tem o pedido achado? (a busca de novo, que não troca um "achou"). */
	boolean isFound(long transactionId);

	/** Quando a transação foi buscada pela última vez. */
	Optional<Instant> searchedAt(long transactionId);

	/** Os resultados "achou" guardados para esse email (o desempate entre transações que disputam o mesmo pedido). */
	List<Stored> findFoundByMessageId(String messageId);

	/** Grava (ou troca) o resultado da transação e publica os eventos dele. */
	void save(OrderSearch search, Instant at);

	/** Marca o nome do pedido como aplicado nessa transação. */
	void markNamed(long transactionId, Instant at);

	record Stored(long transactionId, ReadOrder read) {
	}
}
