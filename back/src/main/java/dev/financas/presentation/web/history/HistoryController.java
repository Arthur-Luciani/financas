package dev.financas.presentation.web.history;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeHistory;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.GetHistoryUseCase;
import dev.financas.application.history.UndoBatchUseCase;
import dev.financas.presentation.web.ChangeResponse;

/** Adapter HTTP do historico de decisoes (ADR-0010). */
@RestController
public class HistoryController {

	private final GetHistoryUseCase getHistoryUseCase;
	private final UndoBatchUseCase undoBatchUseCase;
	private final ChangeRecorder recorder;

	public HistoryController(GetHistoryUseCase getHistoryUseCase, UndoBatchUseCase undoBatchUseCase,
			ChangeRecorder recorder) {
		this.getHistoryUseCase = getHistoryUseCase;
		this.undoBatchUseCase = undoBatchUseCase;
		this.recorder = recorder;
	}

	/**
	 * Desfaz um lote. Responde quantas transacoes voltaram e o lote do desfazer (que se
	 * desfaz para refazer). Conflito: 409 com os lotes a desfazer antes.
	 */
	@PostMapping("/api/history/{batchId}/undo")
	public ChangeResponse undo(@PathVariable long batchId) {
		int changed = undoBatchUseCase.execute(batchId);
		return new ChangeResponse(changed, recorder.lastBatchId());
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
