package dev.financas.history.application;

import java.util.List;

/**
 * O lote não pode ser desfeito agora: algo dele mudou depois. A tela mostra quais lotes desfazer
 * antes.
 */
public class UndoConflictException extends IllegalStateException {

	private final transient List<ChangeHistory.BatchSummary> later;

	public UndoConflictException(List<ChangeHistory.BatchSummary> later) {
		super(later.isEmpty() ? "Algo deste lote mudou depois e ele não pode ser desfeito"
				: "Algo deste lote mudou depois. Desfaça antes: "
						+ String.join("; ", later.stream().map(ChangeHistory.BatchSummary::summary).toList()));
		this.later = List.copyOf(later);
	}

	/** Os lotes posteriores que mexeram nas mesmas coisas, do mais novo para o mais velho. */
	public List<ChangeHistory.BatchSummary> later() {
		return later;
	}
}
