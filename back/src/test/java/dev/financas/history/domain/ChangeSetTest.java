package dev.financas.history.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;

class ChangeSetTest {

	private static final Instant AT = Instant.parse("2026-10-09T12:00:00Z");

	private static final AggregateKey A = new AggregateKey("transaction", 1);

	private static final AggregateKey B = new AggregateKey("transaction", 2);

	private static final AggregateKey C = new AggregateKey("transaction", 3);

	private static final AggregateKey D = new AggregateKey("account", 4);

	@Test
	void undoingRecreatesTheDeletedThenRestoresTheChangedThenRemovesTheCreatedInReverseOrder() {
		ChangeSet changeSet = changeSet(ChangeCause.TRANSACTION, "Juntar",
				new AggregateChange(C, null, "c criada"), new AggregateChange(A, "a antes", "a depois"),
				new AggregateChange(B, "b antes", null), new AggregateChange(D, null, "d criada"));

		assertThat(changeSet.undoSteps()).containsExactly(new UndoStep(B, "b antes"), new UndoStep(A, "a antes"),
				new UndoStep(D, null), new UndoStep(C, null));
	}

	@Test
	void undoingRecreatesTheDeletedInReverseOrderOfTheDeletion() {
		ChangeSet changeSet = changeSet(ChangeCause.UNDO, "Desfazer: Cadastro",
				new AggregateChange(C, "c antes", null), new AggregateChange(B, "b antes", null),
				new AggregateChange(D, "d antes", null));

		assertThat(changeSet.undoSteps()).containsExactly(new UndoStep(D, "d antes"), new UndoStep(B, "b antes"),
				new UndoStep(C, "c antes"));
	}

	@Test
	void anUndoStepWithoutStateRemovesTheAggregate() {
		assertThat(new UndoStep(A, null).removes()).isTrue();
		assertThat(new UndoStep(A, "estado").removes()).isFalse();
	}

	@Test
	void aChangeSetAlreadyUndoneIsNotUndoneAgain() {
		ChangeSet undone = new ChangeSet(1, AT, ChangeCause.TRANSACTION, "Classificar", null, 2L,
				List.of(new AggregateChange(A, "pendente", "Mercado")));

		assertThatThrownBy(undone::undoSteps).isInstanceOf(IllegalStateException.class)
			.hasMessage("Esta alteração já foi desfeita");
	}

	@Test
	void aChangeSetFromASourceIsNotUndone() {
		ChangeSet anchor = changeSet(ChangeCause.ANCHOR, "Âncora", new AggregateChange(A, null, "abertura"));

		assertThatThrownBy(anchor::undoSteps).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("não se desfaz");
	}

	@Test
	void aSynchronizationIsNotUndone() {
		ChangeSet sync = changeSet(ChangeCause.SYNC, "Sincronização", new AggregateChange(A, null, "pendente"));

		assertThatThrownBy(sync::undoSteps).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("não se desfaz");
	}

	@Test
	void theConflictsAreTheAggregatesThatAreNoLongerAsTheChangeSetLeftThem() {
		ChangeSet changeSet = changeSet(ChangeCause.TRANSACTION, "Juntar", new AggregateChange(A, "a antes", "a depois"),
				new AggregateChange(B, "b antes", null), new AggregateChange(C, null, "c criada"));
		Map<AggregateKey, Object> now = Map.of(A, "a depois", B, "b voltou", C, "c mudou");

		assertThat(changeSet.conflicts((key, after) -> Objects.equals(now.get(key), after))).containsExactly(B, C);
	}

	@Test
	void withoutConflictsTheCurrentStateIsTheAfterOfEveryChange() {
		ChangeSet changeSet = changeSet(ChangeCause.TRANSACTION, "Juntar", new AggregateChange(A, "a antes", "a depois"),
				new AggregateChange(B, "b antes", null));
		Map<AggregateKey, Object> now = Map.of(A, "a depois");

		assertThat(changeSet.conflicts((key, after) -> Objects.equals(now.get(key), after))).isEmpty();
	}

	@Test
	void theSummaryOfTheUndoDoesNotChainPrefixes() {
		assertThat(changeSet(ChangeCause.TRANSACTION, "Classificar: Mercado").undoSummary())
			.isEqualTo("Desfazer: Classificar: Mercado");
		assertThat(changeSet(ChangeCause.UNDO, "Desfazer: Classificar: Mercado").undoSummary())
			.isEqualTo("Refazer: Classificar: Mercado");
		assertThat(changeSet(ChangeCause.UNDO, "Refazer: Classificar: Mercado").undoSummary())
			.isEqualTo("Desfazer: Classificar: Mercado");
	}

	private static ChangeSet changeSet(ChangeCause cause, String summary, AggregateChange... changes) {
		return new ChangeSet(1, AT, cause, summary, null, null, List.of(changes));
	}
}
