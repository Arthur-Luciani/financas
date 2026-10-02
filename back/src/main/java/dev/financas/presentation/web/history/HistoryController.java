package dev.financas.presentation.web.history;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeHistory;
import dev.financas.application.history.GetHistoryUseCase;

/** Adapter HTTP do historico de decisoes (ADR-0010). */
@RestController
public class HistoryController {

	private final GetHistoryUseCase getHistoryUseCase;

	public HistoryController(GetHistoryUseCase getHistoryUseCase) {
		this.getHistoryUseCase = getHistoryUseCase;
	}

	/** {@code GET /api/history?limit=50}: os lotes mais recentes (tela Atividade). */
	@GetMapping("/api/history")
	public List<ChangeHistory.BatchSummary> recent(@RequestParam(defaultValue = "50") int limit) {
		return getHistoryUseCase.recent(limit);
	}

	/** {@code GET /api/transactions/{id}/history}: o que aconteceu com uma transacao. */
	@GetMapping("/api/transactions/{id}/history")
	public List<ChangeHistory.TransactionEntry> ofTransaction(@PathVariable long id) {
		return getHistoryUseCase.ofTransaction(id);
	}
}
