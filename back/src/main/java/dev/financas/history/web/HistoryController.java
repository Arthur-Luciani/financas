package dev.financas.history.web;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.UndoBatchUseCase;

/** O histórico: os lotes, paginados (seção Histórico do Sistema) e desfazer um lote. */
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
	HistoryResponse page(@RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(required = false) Long upTo) {
		GetHistoryUseCase.HistoryPage page = getHistory.page(offset, limit, upTo);
		return new HistoryResponse(page.total(), page.newest(), page.batches().stream().map(BatchView::of).toList());
	}

	@PostMapping("/{id}/undo")
	UndoResponse undo(@PathVariable long id) {
		return new UndoResponse(undoBatch.execute(id));
	}

	/**
	 * @param total quantos lotes há (até {@code upTo}, se dado)
	 * @param newest o lote mais novo considerado: passá-lo como {@code upTo} nas páginas seguintes fixa o conjunto
	 * @param batches a página, do mais novo para o mais velho
	 */
	record HistoryResponse(int total, @Nullable Long newest, List<BatchView> batches) {
	}

	/** @param batchId o lote do desfazer (desfazê-lo é refazer); nulo se nada mudou */
	record UndoResponse(@Nullable Long batchId) {
	}
}
