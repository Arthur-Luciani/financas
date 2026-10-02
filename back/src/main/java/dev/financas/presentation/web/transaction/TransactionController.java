package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.payee.AddRuleUseCase;
import dev.financas.application.payee.GetPayeeBookUseCase;
import dev.financas.application.transaction.CorrectTransactionUseCase;
import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.ListTransactionsUseCase;
import dev.financas.application.transaction.RecategorizeUseCase;
import dev.financas.application.transaction.RenameUseCase;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.presentation.web.ChangeResponse;

/** Adapter HTTP de transacoes: consulta do mes, correcao de categoria e nome. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final ListTransactionsUseCase listTransactionsUseCase;
	private final GetMonthSummaryUseCase getMonthSummaryUseCase;
	private final RecategorizeUseCase recategorizeUseCase;
	private final RenameUseCase renameUseCase;
	private final GetPayeeBookUseCase getPayeeBookUseCase;
	private final AddRuleUseCase addRuleUseCase;
	private final CorrectTransactionUseCase correctTransactionUseCase;
	private final ChangeRecorder recorder;

	public TransactionController(ListTransactionsUseCase listTransactionsUseCase,
			GetMonthSummaryUseCase getMonthSummaryUseCase, RecategorizeUseCase recategorizeUseCase,
			RenameUseCase renameUseCase, GetPayeeBookUseCase getPayeeBookUseCase, AddRuleUseCase addRuleUseCase,
			CorrectTransactionUseCase correctTransactionUseCase, ChangeRecorder recorder) {
		this.listTransactionsUseCase = listTransactionsUseCase;
		this.getMonthSummaryUseCase = getMonthSummaryUseCase;
		this.recategorizeUseCase = recategorizeUseCase;
		this.renameUseCase = renameUseCase;
		this.getPayeeBookUseCase = getPayeeBookUseCase;
		this.addRuleUseCase = addRuleUseCase;
		this.correctTransactionUseCase = correctTransactionUseCase;
		this.recorder = recorder;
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
	public ChangeResponse recategorize(@PathVariable long id, @RequestBody RecategorizeRequest request) {
		int changed = recategorizeUseCase.execute(new RecategorizeUseCase.Command(id, request.categoryId(),
				request.extraordinary(), request.updateRule()));
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	/**
	 * Quantas transacoes o escopo vai alcancar, para a tela mostrar antes de salvar:
	 * {@code {"count": 4}}. Sem condicao, o "sempre para este favorecido"; com
	 * {@code amountMin}/{@code amountMax}/{@code description}, a regra "sempre que for".
	 */
	@GetMapping("/{id}/rule-scope")
	public Map<String, Integer> ruleScope(@PathVariable long id, @RequestParam(required = false) BigDecimal amountMin,
			@RequestParam(required = false) BigDecimal amountMax, @RequestParam(required = false) String description) {
		if (amountMin == null && amountMax == null && description == null) {
			return Map.of("count", recategorizeUseCase.ruleScope(id));
		}
		// so a condicao importa para o alcance; o resultado (categoria 0) nao e gravado
		return Map.of("count",
				addRuleUseCase.scope(new AddRuleUseCase.Command(id, amountMin, amountMax, description, null, 0L, false)));
	}

	/**
	 * "Sempre que for R$ X para Fulano": cria a regra a partir desta transacao (a direcao e
	 * a dela) e responde quantas transacoes mudaram.
	 */
	@PostMapping("/{id}/rule")
	public ChangeResponse addRule(@PathVariable long id, @RequestBody AddRuleRequest request) {
		int changed = addRuleUseCase.execute(new AddRuleUseCase.Command(id, request.amountMin(), request.amountMax(),
				request.description(), request.title(), request.categoryId(),
				Boolean.TRUE.equals(request.extraordinary())));
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	/**
	 * A correcao da gaveta numa acao so (nome e categoria juntos, um lote so no historico):
	 * {@code name} nulo nao mexe no nome; {@code categoryId} nulo nao mexe na categoria.
	 */
	@PostMapping("/{id}/correction")
	public ChangeResponse correct(@PathVariable long id, @RequestBody CorrectionRequest request) {
		int changed = correctTransactionUseCase.execute(new CorrectTransactionUseCase.Command(id, request.name(),
				request.nameScope(), request.categoryId(), Boolean.TRUE.equals(request.extraordinary()),
				Boolean.TRUE.equals(request.updateRule())));
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	public record CorrectionRequest(String name, RenameUseCase.Scope nameScope, Long categoryId, Boolean extraordinary,
			Boolean updateRule) {
	}

	public record AddRuleRequest(BigDecimal amountMin, BigDecimal amountMax, String description, String title,
			Long categoryId, Boolean extraordinary) {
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
