package dev.financas.history.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;

/**
 * Uma alteração gravada no histórico, com o antes e o depois de cada agregado que mudou.
 *
 * @param undoes   a alteração que esta desfaz; nulo se não é um desfazer
 * @param undoneBy a alteração que desfez esta; nulo se não foi desfeita
 */
public record ChangeSet(long id, Instant at, ChangeCause cause, String summary, Long undoes, Long undoneBy,
		List<AggregateChange> changes) {

	private static final String UNDO_PREFIX = "Desfazer: ";

	private static final String REDO_PREFIX = "Refazer: ";

	public ChangeSet {
		Objects.requireNonNull(at, "at must not be null");
		Objects.requireNonNull(cause, "cause must not be null");
		Objects.requireNonNull(summary, "summary must not be null");
		changes = List.copyOf(changes);
	}

	/**
	 * Os passos para voltar ao antes: primeiro recria os apagados (na ordem inversa da exclusão, a
	 * mãe antes das filhas: desfazer a criação de contas, favorecidos e regras apagou as regras
	 * primeiro, e refazer volta pelas contas), depois volta os alterados, por fim apaga os criados
	 * (na ordem inversa, as filhas antes da mãe). Assim um lançamento de fato volta para a transação
	 * recriada antes que a outra o largue.
	 *
	 * @throws IllegalStateException se a alteração já foi desfeita ou não se desfaz
	 */
	public List<UndoStep> undoSteps() {
		if (undoneBy != null) {
			throw new IllegalStateException("Esta alteração já foi desfeita");
		}
		if (!cause.undoable()) {
			throw new IllegalStateException(
					"\"" + cause.label() + "\" vem de uma fonte e não se desfaz: é fato, não decisão");
		}
		List<UndoStep> steps = new ArrayList<>();
		for (AggregateChange change : changes.reversed()) {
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
	 * Os agregados que não estão mais como a alteração os deixou (conflito pelo estado, ADR-0010).
	 *
	 * @param asLeft o agregado da chave está como este "depois" (nulo = não existe)? Quem chama dá o
	 *               critério: o desfazer não conta o que a fonte revisou depois
	 */
	public List<AggregateKey> conflicts(BiPredicate<AggregateKey, Object> asLeft) {
		return changes.stream()
			.filter(change -> !asLeft.test(change.key(), change.after()))
			.map(AggregateChange::key)
			.toList();
	}

	/**
	 * O resumo da alteração que desfaz esta: "Desfazer: X"; desfazer um "Desfazer: X" é "Refazer: X", e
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
