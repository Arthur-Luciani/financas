package dev.financas.history.application;

import java.util.List;

/**
 * A alteração não pode ser desfeita agora: algo dela mudou depois. A tela mostra quais alterações desfazer
 * antes.
 */
public class UndoConflictException extends IllegalStateException {

	private static final long serialVersionUID = 1L;

	private final transient List<ChangeHistory.ChangeSetSummary> later;

	public UndoConflictException(List<ChangeHistory.ChangeSetSummary> later) {
		super(message(later));
		this.later = List.copyOf(later);
	}

	private static String message(List<ChangeHistory.ChangeSetSummary> later) {
		List<String> fromSources = later.stream().filter(changeSet -> !changeSet.cause().undoable())
			.map(ChangeHistory.ChangeSetSummary::summary)
			.toList();
		if (!fromSources.isEmpty()) {
			return "Algo desta alteração mudou depois por uma fonte (" + String.join("; ", fromSources)
					+ ") e ele não pode mais ser desfeito";
		}
		if (later.isEmpty()) {
			return "Algo desta alteração mudou depois e ela não pode ser desfeita";
		}
		return "Algo desta alteração mudou depois. Desfaça antes: "
				+ String.join("; ", later.stream().map(ChangeHistory.ChangeSetSummary::summary).toList());
	}

	/** As alterações posteriores que mexeram nas mesmas coisas, do mais novo para o mais velho. */
	public List<ChangeHistory.ChangeSetSummary> later() {
		return later;
	}
}
