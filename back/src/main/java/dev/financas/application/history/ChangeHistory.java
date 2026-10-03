package dev.financas.application.history;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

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

	/** Um lote com tudo o que ele mudou (para desfazer). */
	Optional<StoredBatch> find(long batchId);

	/**
	 * Os lotes depois de {@code batchId} que mexeram nestas transacoes, favorecidos ou regras,
	 * do mais novo para o mais velho: o que precisa ser desfeito antes (conflito).
	 */
	List<BatchSummary> laterTouching(long batchId, Collection<Long> transactionIds, Collection<Long> payeeIds,
			Collection<Long> ruleIds);

	/**
	 * Um lote na lista da tela Atividade.
	 *
	 * @param undoes   o lote que este desfaz; nulo se nao e um desfazer
	 * @param undoneBy o lote que desfez este; nulo se nao foi desfeito
	 */
	record BatchSummary(long id, Instant at, ChangeCause cause, String summary, int transactionCount,
			int payeeCount, int ruleCount, Long undoes, Long undoneBy) {
	}

	/** Um lote guardado, com o antes e o depois de tudo o que ele mudou. */
	record StoredBatch(long id, Instant at, ChangeCause cause, String summary, Long undoes, Long undoneBy,
			List<ChangeBatch.TransactionChange> transactions, List<ChangeBatch.PayeeChange> payees,
			List<ChangeBatch.RuleChange> rules, List<ChangeBatch.FactChange> facts) {
	}

	/** Uma linha do historico de uma transacao. */
	record TransactionEntry(long batchId, Instant at, ChangeCause cause, String summary, TransactionDecision before,
			TransactionDecision after) {
	}
}
