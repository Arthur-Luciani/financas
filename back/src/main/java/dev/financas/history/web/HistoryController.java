package dev.financas.history.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.UndoBatchUseCase;

/** O histórico: os lotes recentes (tela Atividade) e desfazer um lote. */
@RestController
@RequestMapping("/api/history")
class HistoryController {

	private final GetHistoryUseCase getHistory;

	private final UndoBatchUseCase undoBatch;

	HistoryController(GetHistoryUseCase getHistory, UndoBatchUseCase undoBatch) {
		this.getHistory = getHistory;
		this.undoBatch = undoBatch;
	}

	@GetMapping
	List<BatchView> recent(@RequestParam(defaultValue = "50") int limit) {
		return getHistory.recent(limit).stream().map(BatchView::of).toList();
	}

	@PostMapping("/{id}/undo")
	UndoResponse undo(@PathVariable long id) {
		return new UndoResponse(undoBatch.execute(id));
	}

	/** @param batchId o lote do desfazer (desfazê-lo é refazer); nulo se nada mudou */
	record UndoResponse(Long batchId) {
	}
}
