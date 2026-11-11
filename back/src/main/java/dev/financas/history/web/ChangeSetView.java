package dev.financas.history.web;

import java.time.Instant;

import dev.financas.history.application.ChangeHistory.ChangeSetSummary;
import dev.financas.history.domain.ChangeCause;
import org.jspecify.annotations.Nullable;

/**
 * Uma alteração na API.
 *
 * @param undoable ainda dá para tentar desfazer (não foi desfeito e a causa permite)
 */
public record ChangeSetView(long id, Instant at, ChangeCause cause, String summary, int changeCount, @Nullable Long undoes,
		@Nullable Long undoneBy, boolean undoable) {

	public static ChangeSetView of(ChangeSetSummary changeSet) {
		return new ChangeSetView(changeSet.id(), changeSet.at(), changeSet.cause(), changeSet.summary(), changeSet.changeCount(),
				changeSet.undoes(), changeSet.undoneBy(), changeSet.undoable());
	}
}
