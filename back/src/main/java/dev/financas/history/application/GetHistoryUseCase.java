package dev.financas.history.application;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.history.domain.AggregateKey;

/** Caso de uso: ler o histórico (a tela Atividade e a linha do tempo de um agregado). */
@Component
public class GetHistoryUseCase {

	private static final int MAX_LIMIT = 500;

	private final ChangeHistory history;

	public GetHistoryUseCase(ChangeHistory history) {
		this.history = history;
	}

	/** Os lotes mais recentes, do mais novo para o mais velho. */
	public List<ChangeHistory.BatchSummary> recent(int limit) {
		return history.recent(Math.max(1, Math.min(limit, MAX_LIMIT)));
	}

	/** Os lotes que mexeram no agregado, do mais novo para o mais velho. */
	public List<ChangeHistory.BatchSummary> of(String type, long id) {
		return history.touching(new AggregateKey(type, id));
	}
}
