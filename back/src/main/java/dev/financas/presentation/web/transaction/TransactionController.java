package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.rule.AddRuleUseCase;
import dev.financas.application.rule.GetClassifierUseCase;
import dev.financas.application.transaction.CorrectTransactionUseCase;
import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.ListTransactionsUseCase;
import dev.financas.application.transaction.RecategorizeUseCase;
import dev.financas.application.transaction.RenameUseCase;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.TransactionKind;
import dev.financas.presentation.web.ChangeResponse;

/** Adapter HTTP de transacoes: consulta do mes, correcao de categoria e nome. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final ListTransactionsUseCase listTransactionsUseCase;
	private final GetMonthSummaryUseCase getMonthSummaryUseCase;
	private final RecategorizeUseCase recategorizeUseCase;
	private final GetClassifierUseCase getClassifierUseCase;
	private final AddRuleUseCase addRuleUseCase;
	private final CorrectTransactionUseCase correctTransactionUseCase;
	private final ChangeRecorder recorder;

	public TransactionController(ListTransactionsUseCase listTransactionsUseCase,
			GetMonthSummaryUseCase getMonthSummaryUseCase, RecategorizeUseCase recategorizeUseCase,
			GetClassifierUseCase getClassifierUseCase, AddRuleUseCase addRuleUseCase,
			CorrectTransactionUseCase correctTransactionUseCase, ChangeRecorder recorder) {
		this.listTransactionsUseCase = listTransactionsUseCase;
		this.getMonthSummaryUseCase = getMonthSummaryUseCase;
		this.recategorizeUseCase = recategorizeUseCase;
		this.getClassifierUseCase = getClassifierUseCase;
		this.addRuleUseCase = addRuleUseCase;
		this.correctTransactionUseCase = correctTransactionUseCase;
		this.recorder = recorder;
	}

	/** {@code GET /api/transactions?period=2026-08} */
	@GetMapping
	public List<TransactionResponse> list(@RequestParam YearMonth period) {
		Classifier book = getClassifierUseCase.execute();
		return listTransactionsUseCase.execute(period).stream().map(t -> TransactionResponse.from(t, book)).toList();
	}

	/** {@code GET /api/transactions/summary?period=2026-08} */
	@GetMapping("/summary")
	public MonthSummaryResponse summary(@RequestParam YearMonth period) {
		return MonthSummaryResponse.from(getMonthSummaryUseCase.execute(period), getClassifierUseCase.execute());
	}

	/**
	 * Quantas transacoes o escopo vai alcancar, para a tela mostrar antes de salvar:
	 * {@code {"count": 4}}. Sem condicao alem do favorecido, o padrao do favorecido; com
	 * alguma (valor, descricao, tipo, dia, ou o nome do extrato no lugar do favorecido), a
	 * regra (ADR-0012).
	 */
	@GetMapping("/{id}/rule-scope")
	public Map<String, Integer> ruleScope(@PathVariable long id, ConditionParams c) {
		if (c.onlyPayee()) {
			return Map.of("count", recategorizeUseCase.ruleScope(id));
		}
		// so a condicao importa para o alcance; o resultado (categoria 0) nao e gravado
		return Map.of("count", addRuleUseCase.scope(c.toCommand(id, null, 0L, false)));
	}

	/**
	 * A regra da sidebar: cria a partir desta transacao (a direcao e a dela), ou edita a que
	 * ela ja segue, e responde quantas transacoes mudaram.
	 */
	@PostMapping("/{id}/rule")
	public ChangeResponse addRule(@PathVariable long id, @RequestBody AddRuleRequest request) {
		int changed = addRuleUseCase.execute(request.condition()
			.toCommand(id, request.title(), request.categoryId(), Boolean.TRUE.equals(request.extraordinary())));
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	/**
	 * A correcao da sidebar numa acao so (nome e categoria juntos, um lote so no historico):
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

	/**
	 * A condicao da regra da sidebar.
	 *
	 * @param byPayee          "e o favorecido desta transacao" (padrao: sim)
	 * @param counterpartyOp   sem {@code byPayee}: como comparar o nome do extrato
	 * @param kinds            tipos aceitos; vazio = qualquer
	 */
	public record ConditionParams(Boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds, BigDecimal amountMin,
			BigDecimal amountMax, Integer dayMin, Integer dayMax) {

		boolean payee() {
			return byPayee == null || byPayee;
		}

		/** So o favorecido: e o padrao dele (apelido e categoria padrao), nao uma regra. */
		boolean onlyPayee() {
			return payee() && descriptionOp == null && (kinds == null || kinds.isEmpty()) && amountMin == null
					&& amountMax == null && dayMin == null && dayMax == null;
		}

		AddRuleUseCase.Command toCommand(long id, String title, Long categoryId, boolean extraordinary) {
			return new AddRuleUseCase.Command(id, payee(), counterpartyOp, counterpartyText, descriptionOp,
					descriptionText, kinds, amountMin, amountMax, dayMin, dayMax, title, categoryId, extraordinary);
		}
	}

	public record AddRuleRequest(Boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds, BigDecimal amountMin,
			BigDecimal amountMax, Integer dayMin, Integer dayMax, String title, Long categoryId,
			Boolean extraordinary) {

		ConditionParams condition() {
			return new ConditionParams(byPayee, counterpartyOp, counterpartyText, descriptionOp, descriptionText, kinds,
					amountMin, amountMax, dayMin, dayMax);
		}
	}
}
