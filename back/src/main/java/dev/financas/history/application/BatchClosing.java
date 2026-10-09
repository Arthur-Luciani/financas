package dev.financas.history.application;

import dev.financas.history.domain.OpenBatch;

/**
 * Quem age ao fim de cada lote, antes de ele ser gravado (ADR-0017): a classificação classifica as
 * pendentes que o lote trouxe e refaz a resolução gravada do que ele tocou. O que for gravado aqui
 * entra no mesmo lote, então desfazê-lo desfaz também o que foi derivado dele.
 *
 * O histórico não conhece quem implementa: cada contexto registra o seu.
 */
public interface BatchClosing {

	/** O lote de fora está para ser gravado; {@code batch} tem o que ele mudou até agora. */
	void closing(OpenBatch batch);
}
