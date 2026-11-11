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

	/** As alterações mais recentes, do mais novo para o mais velho. */
	public List<ChangeHistory.ChangeSetSummary> recent(int limit) {
		return history.recent(Math.max(1, Math.min(limit, MAX_LIMIT)));
	}

	/** Uma página do histórico, com o total de alterações (até {@code upTo}, se dado). */
	public HistoryPage page(int offset, int limit, Long upTo) {
		List<ChangeHistory.ChangeSetSummary> newest = history.page(0, 1, upTo);
		return new HistoryPage(history.count(upTo), newest.isEmpty() ? null : newest.getFirst().id(),
				history.page(Math.max(0, offset), Math.max(1, Math.min(limit, MAX_LIMIT)), upTo));
	}

	/**
	 * Uma página do histórico de alterações.
	 *
	 * @param total   quantas alterações há (até {@code upTo}, se dado)
	 * @param newest  a alteração mais novo considerado, para quem pagina fixar o {@code upTo}; nulo sem alterações
	 * @param changeSets só a página
	 */
	public record HistoryPage(int total, Long newest, List<ChangeHistory.ChangeSetSummary> changeSets) {
	}

	/** As alterações que mexeram no agregado, do mais novo para o mais velho. */
	public List<ChangeHistory.ChangeSetSummary> of(String type, long id) {
		return history.touching(new AggregateKey(type, id));
	}
}
