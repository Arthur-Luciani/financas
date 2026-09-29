package dev.financas.presentation.web.transaction;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.ListTransactionsUseCase;
import dev.financas.application.transaction.RecategorizeUseCase;
import dev.financas.application.transaction.SetTitleUseCase;

/** Adapter HTTP de transacoes: consulta do mes, correcao de categoria e nome. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final ListTransactionsUseCase listTransactionsUseCase;
	private final GetMonthSummaryUseCase getMonthSummaryUseCase;
	private final RecategorizeUseCase recategorizeUseCase;
	private final SetTitleUseCase setTitleUseCase;

	public TransactionController(ListTransactionsUseCase listTransactionsUseCase,
			GetMonthSummaryUseCase getMonthSummaryUseCase, RecategorizeUseCase recategorizeUseCase,
			SetTitleUseCase setTitleUseCase) {
		this.listTransactionsUseCase = listTransactionsUseCase;
		this.getMonthSummaryUseCase = getMonthSummaryUseCase;
		this.recategorizeUseCase = recategorizeUseCase;
		this.setTitleUseCase = setTitleUseCase;
	}

	/** {@code GET /api/transactions?period=2026-08} */
	@GetMapping
	public List<TransactionResponse> list(@RequestParam YearMonth period) {
		return listTransactionsUseCase.execute(period).stream().map(TransactionResponse::from).toList();
	}

	/** {@code GET /api/transactions/summary?period=2026-08} */
	@GetMapping("/summary")
	public MonthSummaryResponse summary(@RequestParam YearMonth period) {
		return MonthSummaryResponse.from(getMonthSummaryUseCase.execute(period));
	}

	/**
	 * Corrige a categoria de uma transacao. {@code updateRule = true} tambem corrige a
	 * regra do favorecido e as transacoes que a seguem. Responde quantas mudaram.
	 */
	@PatchMapping("/{id}")
	public Map<String, Integer> recategorize(@PathVariable long id, @RequestBody RecategorizeRequest request) {
		int changed = recategorizeUseCase.execute(new RecategorizeUseCase.Command(id, request.categoryId(),
				request.extraordinary(), request.updateRule()));
		return Map.of("changed", changed);
	}

	/**
	 * Quantas transacoes o "sempre para este favorecido" vai alcancar, para a tela mostrar
	 * antes de salvar: {@code {"count": 4}}.
	 */
	@GetMapping("/{id}/rule-scope")
	public Map<String, Integer> ruleScope(@PathVariable long id) {
		return Map.of("count", recategorizeUseCase.ruleScope(id));
	}

	/** Da nome a uma transacao ({@code {"title": "Churrasco"}}; vazio volta ao favorecido). */
	@PutMapping("/{id}/title")
	public TransactionResponse setTitle(@PathVariable long id, @RequestBody SetTitleRequest request) {
		return TransactionResponse.from(setTitleUseCase.execute(id, request.title()));
	}

	public record SetTitleRequest(String title) {
	}

	public record RecategorizeRequest(long categoryId, boolean extraordinary, boolean updateRule) {
	}
}
