package dev.financas.history.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Um lote gravado no histórico, com o antes e o depois de cada agregado que mudou.
 *
 * @param undoes   o lote que este desfaz; nulo se não é um desfazer
 * @param undoneBy o lote que desfez este; nulo se não foi desfeito
 */
public record ChangeBatch(long id, Instant at, ChangeCause cause, String summary, Long undoes, Long undoneBy,
		List<AggregateChange> changes) {

	private static final String UNDO_PREFIX = "Desfazer: ";

	private static final String REDO_PREFIX = "Refazer: ";

	public ChangeBatch {
		Objects.requireNonNull(at, "at must not be null");
		Objects.requireNonNull(cause, "cause must not be null");
		Objects.requireNonNull(summary, "summary must not be null");
		changes = List.copyOf(changes);
	}

	/**
	 * Os passos para voltar ao antes: primeiro recria os apagados (na ordem do lote), depois volta
	 * os alterados, por fim apaga os criados (na ordem inversa, as filhas antes da mãe). Assim um
	 * lançamento de fato volta para a transação recriada antes que a outra o largue.
	 *
	 * @throws IllegalStateException se o lote já foi desfeito ou não se desfaz
	 */
	public List<UndoStep> undoSteps() {
		if (undoneBy != null) {
			throw new IllegalStateException("Este lote já foi desfeito");
		}
		if (!cause.undoable()) {
			throw new IllegalStateException(
					"\"" + cause.label() + "\" vem de uma fonte e não se desfaz: é fato, não decisão");
		}
		List<UndoStep> steps = new ArrayList<>();
		for (AggregateChange change : changes) {
			if (change.isDeletion()) {
				steps.add(new UndoStep(change.key(), change.before()));
			}
		}
		for (AggregateChange change : changes) {
			if (!change.isCreation() && !change.isDeletion()) {
				steps.add(new UndoStep(change.key(), change.before()));
			}
		}
		for (AggregateChange change : changes.reversed()) {
			if (change.isCreation()) {
				steps.add(new UndoStep(change.key(), null));
			}
		}
		return steps;
	}

	/**
	 * Os agregados que não estão mais como o lote os deixou (conflito pelo estado, ADR-0010).
	 *
	 * @param current o estado atual de cada agregado; nulo se não existe
	 */
	public List<AggregateKey> conflicts(Function<AggregateKey, Object> current) {
		return changes.stream()
			.filter(change -> !Objects.equals(current.apply(change.key()), change.after()))
			.map(AggregateChange::key)
			.toList();
	}

	/**
	 * O resumo do lote que desfaz este: "Desfazer: X"; desfazer um "Desfazer: X" é "Refazer: X", e
	 * desfazer um "Refazer: X" volta a "Desfazer: X", sem encadear prefixos.
	 */
	public String undoSummary() {
		if (summary.startsWith(UNDO_PREFIX)) {
			return REDO_PREFIX + summary.substring(UNDO_PREFIX.length());
		}
		if (summary.startsWith(REDO_PREFIX)) {
			return UNDO_PREFIX + summary.substring(REDO_PREFIX.length());
		}
		return UNDO_PREFIX + summary;
	}
}
