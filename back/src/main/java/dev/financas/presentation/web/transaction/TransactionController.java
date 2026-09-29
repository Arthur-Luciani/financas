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

import dev.financas.application.payee.GetPayeeBookUseCase;
import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.ListTransactionsUseCase;
import dev.financas.application.transaction.RecategorizeUseCase;
import dev.financas.application.transaction.RenameUseCase;
import dev.financas.domain.payee.PayeeBook;

/** Adapter HTTP de transacoes: consulta do mes, correcao de categoria e nome. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final ListTransactionsUseCase listTransactionsUseCase;
	private final GetMonthSummaryUseCase getMonthSummaryUseCase;
	private final RecategorizeUseCase recategorizeUseCase;
	private final RenameUseCase renameUseCase;
	private final GetPayeeBookUseCase getPayeeBookUseCase;

	public TransactionController(ListTransactionsUseCase listTransactionsUseCase,
			GetMonthSummaryUseCase getMonthSummaryUseCase, RecategorizeUseCase recategorizeUseCase,
			RenameUseCase renameUseCase, GetPayeeBookUseCase getPayeeBookUseCase) {
		this.listTransactionsUseCase = listTransactionsUseCase;
		this.getMonthSummaryUseCase = getMonthSummaryUseCase;
		this.recategorizeUseCase = recategorizeUseCase;
		this.renameUseCase = renameUseCase;
		this.getPayeeBookUseCase = getPayeeBookUseCase;
	}

	/** {@code GET /api/transactions?period=2026-08} */
	@GetMapping
	public List<TransactionResponse> list(@RequestParam YearMonth period) {
		PayeeBook book = getPayeeBookUseCase.execute();
		return listTransactionsUseCase.execute(period).stream().map(t -> TransactionResponse.from(t, book)).toList();
	}

	/** {@code GET /api/transactions/summary?period=2026-08} */
	@GetMapping("/summary")
	public MonthSummaryResponse summary(@RequestParam YearMonth period) {
		return MonthSummaryResponse.from(getMonthSummaryUseCase.execute(period), getPayeeBookUseCase.execute());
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

	/**
	 * Da nome a uma transacao: {@code {"name": "Churrasco", "scope": "ONLY_THIS"}} vale so
	 * para ela; {@code "scope": "PAYEE"} vira o apelido do favorecido. Vazio tira o nome.
	 */
	@PutMapping("/{id}/name")
	public TransactionResponse rename(@PathVariable long id, @RequestBody RenameRequest request) {
		RenameUseCase.Scope scope = request.scope() == null ? RenameUseCase.Scope.ONLY_THIS : request.scope();
		return TransactionResponse.from(renameUseCase.execute(id, request.name(), scope),
				getPayeeBookUseCase.execute());
	}

	public record RenameRequest(String name, RenameUseCase.Scope scope) {
	}

	public record RecategorizeRequest(long categoryId, boolean extraordinary, boolean updateRule) {
	}
}
