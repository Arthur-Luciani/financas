package dev.financas.history.web;

import java.time.Instant;

import dev.financas.history.application.ChangeHistory.BatchSummary;
import dev.financas.history.domain.ChangeCause;
import org.jspecify.annotations.Nullable;

/**
 * Um lote na API.
 *
 * @param undoable ainda dá para tentar desfazer (não foi desfeito e a causa permite)
 */
public record BatchView(long id, Instant at, ChangeCause cause, String summary, int changeCount, @Nullable Long undoes,
		@Nullable Long undoneBy, boolean undoable) {

	public static BatchView of(BatchSummary batch) {
		return new BatchView(batch.id(), batch.at(), batch.cause(), batch.summary(), batch.changeCount(),
				batch.undoes(), batch.undoneBy(), batch.undoable());
	}
}
