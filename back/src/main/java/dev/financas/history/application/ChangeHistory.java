package dev.financas.history.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;

/** Port do histórico, só de inclusão (ADR-0010, ADR-0016). */
public interface ChangeHistory {

	/** Grava o lote e as mudanças dele; devolve o id do lote. */
	long save(Instant at, OpenBatch batch);

	/** Os lotes mais recentes, do mais novo para o mais velho. */
	List<BatchSummary> recent(int limit);

	/**
	 * Uma página dos lotes, do mais novo para o mais velho, olhando só os lotes até {@code upTo} (inclusive; nulo =
	 * todos): quem pagina fixa o {@code upTo} para os lotes novos não empurrarem as páginas.
	 */
	List<BatchSummary> page(int offset, int limit, Long upTo);

	/** Quantos lotes há até {@code upTo} (inclusive; nulo = todos). */
	int count(Long upTo);

	/** Os lotes que mexeram no agregado, do mais novo para o mais velho (a linha do tempo). */
	List<BatchSummary> touching(AggregateKey key);

	/**
	 * Os lotes da causa que mexeram em algum agregado do tipo, do mais novo para o mais velho (o ciclo do
	 * Início procura neles a última sincronização com novidade).
	 */
	List<BatchSummary> withType(ChangeCause cause, String aggregateType, int limit);

	/** Os lotes destas causas desde {@code from} (exclusive), com o antes e o depois, do mais velho para o mais novo. */
	List<ChangeBatch> since(Instant from, Set<ChangeCause> causes);

	/** Um lote com o antes e o depois de tudo o que ele mudou. */
	Optional<ChangeBatch> find(long batchId);

	/**
	 * Os lotes depois de {@code batchId} que mexeram nestes agregados, do mais novo para o mais
	 * velho: o que precisa ser desfeito antes (conflito).
	 */
	List<BatchSummary> laterTouching(long batchId, Collection<AggregateKey> keys);

	/**
	 * Um lote na lista.
	 *
	 * @param changeCount quantos agregados ele mudou
	 * @param undoes      o lote que este desfaz; nulo se não é um desfazer
	 * @param undoneBy    o lote que desfez este; nulo se não foi desfeito
	 */
	record BatchSummary(long id, Instant at, ChangeCause cause, String summary, int changeCount, Long undoes,
			Long undoneBy) {

		/** Ainda dá para desfazer (sem olhar conflito): não foi desfeito e a causa permite. */
		public boolean undoable() {
			return undoneBy == null && cause.undoable();
		}
	}
}
