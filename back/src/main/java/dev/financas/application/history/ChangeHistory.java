package dev.financas.application.history;

import java.time.Instant;
import java.util.List;

/**
 * Port do historico de decisoes, so de inclusao (ADR-0010), implementado por
 * {@code infra.history}.
 */
public interface ChangeHistory {

	/** Grava o lote e o que ele mudou; devolve o id do lote. */
	long save(ChangeBatch batch);

	/** Os lotes mais recentes, do mais novo para o mais velho. */
	List<BatchSummary> recent(int limit);

	/** O que aconteceu com uma transacao, do mais novo para o mais velho. */
	List<TransactionEntry> ofTransaction(long transactionId);

	/** Um lote na lista da tela Atividade. */
	record BatchSummary(long id, Instant at, ChangeCause cause, String summary, int transactionCount,
			int payeeCount) {
	}

	/** Uma linha do historico de uma transacao. */
	record TransactionEntry(long batchId, Instant at, ChangeCause cause, String summary, TransactionDecision before,
			TransactionDecision after) {
	}
}
