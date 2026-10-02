package dev.financas.application.history;

import java.util.List;

import org.springframework.stereotype.Component;

/** Caso de uso: ler o historico de decisoes (tela Atividade e historico da gaveta). */
@Component
public class GetHistoryUseCase {

	private final ChangeHistory history;

	public GetHistoryUseCase(ChangeHistory history) {
		this.history = history;
	}

	/** Os lotes mais recentes, do mais novo para o mais velho. */
	public List<ChangeHistory.BatchSummary> recent(int limit) {
		return history.recent(Math.max(1, Math.min(limit, 500)));
	}

	/** O que aconteceu com uma transacao, do mais novo para o mais velho. */
	public List<ChangeHistory.TransactionEntry> ofTransaction(long transactionId) {
		return history.ofTransaction(transactionId);
	}
}
