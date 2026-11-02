package dev.financas.classification.application.order;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.classification.domain.order.SearchOutcome;

/** O resultado da busca por transação (port). Fato externo: não passa por lote. */
public interface OrderSearchRepository {

	/** As transações que já têm resultado guardado. */
	Set<Long> searched();

	/** Os resultados "achou" guardados. */
	List<Stored> found();

	/** Os resultados "achou" cujo nome ainda não foi aplicado. */
	List<Stored> unnamed();

	/** Marca o nome do pedido como aplicado nessas transações. */
	void markNamed(Collection<Long> transactionIds, Instant at);

	/** Todos os resultados guardados. */
	List<Row> all();

	/** Grava (ou troca) o resultado da transação. */
	void save(long transactionId, SearchOutcome outcome, Instant at);

	record Stored(long transactionId, ReadOrder read) {
	}

	/**
	 * Uma linha do resultado guardado.
	 *
	 * @param reader o leitor (o modelo), só no "achou"
	 */
	record Row(long transactionId, Kind kind, @Nullable String reader) {
	}

	enum Kind {
		FOUND, NOTHING, AMBIGUOUS
	}
}
