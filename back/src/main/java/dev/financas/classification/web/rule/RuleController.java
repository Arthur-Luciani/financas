package dev.financas.classification.web.rule;

import java.time.YearMonth;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.PreviewReport;
import dev.financas.classification.application.suggestion.SuggestionsUseCase;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
import dev.financas.classification.web.correction.CorrectionRequest;
import dev.financas.classification.web.correction.OutcomeView;
import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.Recorded;
import dev.financas.history.web.ChangeSetView;

/**
 * A tela Regras (ADR-0012, item 6) e as sugestões de regra. Toda escrita devolve a alteração do histórico.
 */
@RestController
@RequestMapping("/api/rules")
class RuleController {

	private final EditRulesUseCase editRules;

	private final SuggestionsUseCase suggestions;

	private final GetHistoryUseCase history;

	RuleController(EditRulesUseCase editRules, SuggestionsUseCase suggestions, GetHistoryUseCase history) {
		this.editRules = editRules;
		this.suggestions = suggestions;
		this.history = history;
	}

	/**
	 * @param followCount quantas transações seguem a regra
	 * @param lastMonth   o último mês em que alguma a seguiu
	 */
	record RuleEntry(RuleView rule, String label, int followCount, @Nullable YearMonth lastMonth) {
	}

	/** @param outcome o que a regra ensinou, para o aviso */
	record RuleChange(RuleView rule, @Nullable Long changeSetId, OutcomeView outcome) {

		static RuleChange of(Recorded<EditRulesUseCase.Saved> recorded) {
			return new RuleChange(RuleView.of(recorded.value().rule()), recorded.changeSetId(),
					OutcomeView.of(recorded.value().outcome()));
		}
	}

	record ChangeSetOnly(@Nullable Long changeSetId) {
	}

	record OrderRequest(@Nullable List<Long> ids) {
	}

	/** @param delete a prévia da exclusão da regra {@code rule.id} */
	record PreviewRequest(@Nullable RuleRequest rule, @Nullable Boolean delete) {
	}

	record DismissRequest(@Nullable String signature) {
	}

	/** Uma sugestão; aceitar é mandar {@code command} para a correção da transação. */
	record SuggestionView(String signature, RuleSuggestions.Kind kind, String text, CorrectionRequest command) {
	}

	@GetMapping
	List<RuleEntry> list() {
		return editRules.list()
			.stream()
			.map(e -> new RuleEntry(RuleView.of(e.rule()), e.label(), e.followCount(), e.lastMonth()))
			.toList();
	}

	@PostMapping
	RuleChange create(@RequestBody RuleRequest request) {
		return RuleChange.of(editRules.create(request.toDomain()));
	}

	@PutMapping("/{id}")
	RuleChange update(@PathVariable long id, @RequestBody RuleRequest request) {
		return RuleChange.of(editRules.update(id, request.toDomain()));
	}

	@DeleteMapping("/{id}")
	ChangeSetOnly delete(@PathVariable long id) {
		return new ChangeSetOnly(editRules.delete(id).changeSetId());
	}

	@PutMapping("/order")
	ChangeSetOnly reorder(@RequestBody OrderRequest request) {
		if (request.ids() == null) {
			throw new IllegalArgumentException("Informe a ordem das regras");
		}
		return new ChangeSetOnly(editRules.reorder(request.ids()).changeSetId());
	}

	/** A prévia de criar ({@code rule} sem id), editar ({@code rule} com id) ou excluir ({@code delete}). */
	@PostMapping("/preview")
	PreviewReport preview(@RequestBody PreviewRequest request) {
		if (request.rule() == null) {
			throw new IllegalArgumentException("Informe a regra");
		}
		if (Boolean.TRUE.equals(request.delete())) {
			if (request.rule().id() == null) {
				throw new IllegalArgumentException("Informe a regra a excluir");
			}
			return editRules.previewDelete(request.rule().id());
		}
		return editRules.preview(request.rule().toDomain());
	}

	@GetMapping("/{id}/history")
	List<ChangeSetView> history(@PathVariable long id) {
		return history.of(ClassificationAggregates.RULE, id).stream().map(ChangeSetView::of).toList();
	}

	@GetMapping("/suggestions")
	List<SuggestionView> suggestions(@RequestParam long transactionId) {
		return suggestions.forTransaction(transactionId)
			.stream()
			.map(s -> new SuggestionView(s.signature(), s.kind(), s.text(), CorrectionRequest.of(s.command())))
			.toList();
	}

	@PostMapping("/suggestions/dismiss")
	void dismiss(@RequestBody DismissRequest request) {
		if (request.signature() == null || request.signature().isBlank()) {
			throw new IllegalArgumentException("Informe a sugestão");
		}
		suggestions.dismissRule(request.signature());
	}
}
