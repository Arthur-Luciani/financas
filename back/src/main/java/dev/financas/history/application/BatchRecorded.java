package dev.financas.history.application;

import java.util.List;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;

/**
 * Quem é avisado depois que um lote foi gravado (ADR-0043): o trabalho em segundo plano que só existe quando algo
 * mudou. O aviso vem uma vez por lote de fora, depois do commit da transação do lote (sem transação ativa, logo
 * depois de gravar); lote desfeito por rollback da transação não avisa. Quem é avisado não pode desfazer nada: a exceção dele vai
 * para o log.
 *
 * O histórico não conhece quem implementa: cada contexto registra o seu.
 */
public interface BatchRecorded {

	void recorded(ChangeCause cause, List<AggregateChange> changes);
}
