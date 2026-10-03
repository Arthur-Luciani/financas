package dev.financas.presentation.web.rule;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.rule.EditRuleUseCase;
import dev.financas.application.rule.RulePreviewer;
import dev.financas.application.rule.RuleView;

/** Adapter HTTP das regras (ADR-0012). */
@RestController
@RequestMapping("/api/rules")
public class RuleController {

	private final EditRuleUseCase editRuleUseCase;

	public RuleController(EditRuleUseCase editRuleUseCase) {
		this.editRuleUseCase = editRuleUseCase;
	}

	/**
	 * O que criar ({@code rule.id} nulo), editar ou excluir ({@code delete}) uma regra
	 * mudaria, sem gravar.
	 */
	@PostMapping("/preview")
	public RulePreviewer.Preview preview(@RequestBody PreviewRequest request) {
		return editRuleUseCase.preview(request.rule().toDomain(), Boolean.TRUE.equals(request.delete()));
	}

	public record PreviewRequest(RuleView rule, Boolean delete) {
	}
}
