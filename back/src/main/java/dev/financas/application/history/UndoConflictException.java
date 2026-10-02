package dev.financas.application.history;

import java.util.List;

/**
 * O lote nao pode ser desfeito agora: alguma transacao ou favorecido dele mudou depois. A
 * tela mostra quais lotes desfazer antes.
 */
public class UndoConflictException extends IllegalStateException {

	private final transient List<ChangeHistory.BatchSummary> later;

	public UndoConflictException(List<ChangeHistory.BatchSummary> later) {
		super("Algo deste lote mudou depois. Desfaça antes: "
				+ String.join("; ", later.stream().map(ChangeHistory.BatchSummary::summary).toList()));
		this.later = List.copyOf(later);
	}

	/** Os lotes posteriores que mexeram nas mesmas transacoes ou favorecidos. */
	public List<ChangeHistory.BatchSummary> later() {
		return later;
	}
}
