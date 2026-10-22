package dev.financas.history.application;

import java.util.List;

/**
 * O lote não pode ser desfeito agora: algo dele mudou depois. A tela mostra quais lotes desfazer
 * antes.
 */
public class UndoConflictException extends IllegalStateException {

	private static final long serialVersionUID = 1L;

	private final transient List<ChangeHistory.BatchSummary> later;

	public UndoConflictException(List<ChangeHistory.BatchSummary> later) {
		super(message(later));
		this.later = List.copyOf(later);
	}

	private static String message(List<ChangeHistory.BatchSummary> later) {
		List<String> fromSources = later.stream().filter(batch -> !batch.cause().undoable())
			.map(ChangeHistory.BatchSummary::summary)
			.toList();
		if (!fromSources.isEmpty()) {
			return "Algo deste lote mudou depois por uma fonte (" + String.join("; ", fromSources)
					+ ") e ele não pode mais ser desfeito";
		}
		if (later.isEmpty()) {
			return "Algo deste lote mudou depois e ele não pode ser desfeito";
		}
		return "Algo deste lote mudou depois. Desfaça antes: "
				+ String.join("; ", later.stream().map(ChangeHistory.BatchSummary::summary).toList());
	}

	/** Os lotes posteriores que mexeram nas mesmas coisas, do mais novo para o mais velho. */
	public List<ChangeHistory.BatchSummary> later() {
		return later;
	}
}
