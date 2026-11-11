package dev.financas.history.application;

import dev.financas.history.domain.OpenChangeSet;

/**
 * Quem age ao fim de cada alteração, antes de ser gravada (ADR-0017): a classificação classifica as
 * pendentes que a alteração trouxe e refaz a resolução gravada do que ela tocou. O que for gravado aqui
 * entra na mesma alteração, então desfazê-la desfaz também o que foi derivado dela.
 *
 * O histórico não conhece quem implementa: cada contexto registra o seu.
 */
public interface ChangeSetClosing {

	/** A alteração de fora está para ser gravada; {@code changeSet} tem o que ela mudou até agora. */
	void closing(OpenChangeSet changeSet);
}
