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
import dev.financas.history.application.UndoChangeSetUseCase;

/** O histórico: as alterações, paginadas (seção Histórico do Sistema) e desfazer uma alteração. */
@RestController
@RequestMapping("/api/history")
class HistoryController {

	private final GetHistoryUseCase getHistory;

	private final UndoChangeSetUseCase undoChangeSet;

	HistoryController(GetHistoryUseCase getHistory, UndoChangeSetUseCase undoChangeSet) {
		this.getHistory = getHistory;
		this.undoChangeSet = undoChangeSet;
	}

	@GetMapping
	HistoryResponse page(@RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(required = false) Long upTo) {
		GetHistoryUseCase.HistoryPage page = getHistory.page(offset, limit, upTo);
		return new HistoryResponse(page.total(), page.newest(), page.changeSets().stream().map(ChangeSetView::of).toList());
	}

	@PostMapping("/{id}/undo")
	UndoResponse undo(@PathVariable long id) {
		return new UndoResponse(undoChangeSet.execute(id));
	}

	/**
	 * @param total quantas alterações há (até {@code upTo}, se dado)
	 * @param newest a alteração mais nova considerada: passá-la como {@code upTo} nas páginas seguintes fixa o conjunto
	 * @param changeSets a página, do mais novo para o mais velho
	 */
	record HistoryResponse(int total, @Nullable Long newest, List<ChangeSetView> changeSets) {
	}

	/** @param changeSetId a alteração do desfazer (desfazê-la é refazer); nulo se nada mudou */
	record UndoResponse(@Nullable Long changeSetId) {
	}
}
