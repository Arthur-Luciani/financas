package dev.financas.presentation.web.rule;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.rule.EditRuleUseCase;
import dev.financas.application.rule.RulePreviewer;
import dev.financas.application.rule.RuleView;
import dev.financas.application.rule.SuggestRulesUseCase;
import dev.financas.presentation.web.ChangeResponse;

/**
 * Adapter HTTP da tela Regras (ADR-0012). As mudancas respondem quantas transacoes mudaram
 * e o lote do historico ({@code {"changed": 3, "batchId": 12}}).
 */
@RestController
@RequestMapping("/api/rules")
public class RuleController {

	private final EditRuleUseCase editRuleUseCase;
	private final SuggestRulesUseCase suggestRulesUseCase;
	private final ChangeRecorder recorder;

	public RuleController(EditRuleUseCase editRuleUseCase, SuggestRulesUseCase suggestRulesUseCase,
			ChangeRecorder recorder) {
		this.editRuleUseCase = editRuleUseCase;
		this.suggestRulesUseCase = suggestRulesUseCase;
		this.recorder = recorder;
	}

	private ChangeResponse changed(int changed) {
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	/** Todas, em ordem de prioridade, com quantas transacoes seguem cada uma. */
	@GetMapping
	public List<EditRuleUseCase.Entry> list() {
		return editRuleUseCase.list();
	}

	/** Os favorecidos cadastrados, para a condicao "favorecido e". */
	@GetMapping("/payees")
	public List<EditRuleUseCase.PayeeOption> payees() {
		return editRuleUseCase.payeeOptions();
	}

	/** Cria no topo da prioridade. */
	@PostMapping
	public ChangeResponse create(@RequestBody RuleView rule) {
		return changed(editRuleUseCase.create(rule.toDomain()));
	}

	/** Edita no lugar; {@code enabled} liga e desliga. */
	@PutMapping("/{id}")
	public ChangeResponse update(@PathVariable long id, @RequestBody RuleView rule) {
		return changed(editRuleUseCase.update(id, rule.toDomain()));
	}

	@DeleteMapping("/{id}")
	public ChangeResponse delete(@PathVariable long id) {
		return changed(editRuleUseCase.delete(id));
	}

	/** A nova ordem: os ids de todas as regras, a primeira vale antes. */
	@PutMapping("/order")
	public ChangeResponse reorder(@RequestBody List<Long> ids) {
		return changed(editRuleUseCase.reorder(ids));
	}

	/**
	 * O que criar ({@code rule.id} nulo), editar ou excluir ({@code delete}) uma regra
	 * mudaria, sem gravar.
	 */
	@PostMapping("/preview")
	public RulePreviewer.Preview preview(@RequestBody PreviewRequest request) {
		return editRuleUseCase.preview(request.rule().toDomain(), Boolean.TRUE.equals(request.delete()));
	}

	/** {@code GET /api/rules/suggestions?transactionId=12}: regras que valeria criar a partir dela. */
	@GetMapping("/suggestions")
	public List<SuggestRulesUseCase.Suggestion> suggestions(@RequestParam long transactionId) {
		return suggestRulesUseCase.forTransaction(transactionId);
	}

	/** "Nao sugerir de novo": {@code {"signature": "REPEATED:NORDEN:2"}}. */
	@PostMapping("/suggestions/dismiss")
	public void dismiss(@RequestBody DismissRequest request) {
		suggestRulesUseCase.dismiss(request.signature());
	}

	public record PreviewRequest(RuleView rule, Boolean delete) {
	}

	public record DismissRequest(String signature) {
	}
}
