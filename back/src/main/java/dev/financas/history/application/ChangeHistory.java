package dev.financas.history.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeSet;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;

/** Port do histórico, só de inclusão (ADR-0010, ADR-0016). */
public interface ChangeHistory {

	/** Grava a alteração e as mudanças dela; devolve o id da alteração. */
	long save(Instant at, OpenChangeSet changeSet);

	/** As alterações mais recentes, do mais novo para o mais velho. */
	List<ChangeSetSummary> recent(int limit);

	/**
	 * Uma página das alterações, do mais novo para o mais velho, olhando só as alterações até {@code upTo} (inclusive; nulo =
	 * todos): quem pagina fixa o {@code upTo} para as alterações novas não empurrarem as páginas.
	 */
	List<ChangeSetSummary> page(int offset, int limit, Long upTo);

	/** Quantas alterações há até {@code upTo} (inclusive; nulo = todos). */
	int count(Long upTo);

	/** A alteração mais nova até {@code upTo} (inclusive; nulo = todas); nula sem alterações. */
	@org.jspecify.annotations.Nullable
	Long newest(Long upTo);

	/** As alterações que mexeram no agregado, do mais novo para o mais velho (a linha do tempo). */
	List<ChangeSetSummary> touching(AggregateKey key);

	/** As alterações destas causas desde {@code from} (exclusive), com o antes e o depois, do mais velho para o mais novo. */
	List<ChangeSet> since(Instant from, Set<ChangeCause> causes);

	/** Uma alteração com o antes e o depois de tudo o que ela mudou. */
	Optional<ChangeSet> find(long changeSetId);

	/**
	 * As alterações depois de {@code changeSetId} que mexeram nestes agregados, do mais novo para o mais
	 * velho: o que precisa ser desfeito antes (conflito).
	 */
	List<ChangeSetSummary> laterTouching(long changeSetId, Collection<AggregateKey> keys);

	/**
	 * Uma alteração na lista.
	 *
	 * @param changeCount quantos agregados ele mudou
	 * @param undoes      a alteração que esta desfaz; nulo se não é um desfazer
	 * @param undoneBy    a alteração que desfez esta; nulo se não foi desfeita
	 */
	record ChangeSetSummary(long id, Instant at, ChangeCause cause, String summary, int changeCount, Long undoes,
			Long undoneBy) {

		/** Ainda dá para desfazer (sem olhar conflito): não foi desfeito e a causa permite. */
		public boolean undoable() {
			return undoneBy == null && cause.undoable();
		}
	}
}
