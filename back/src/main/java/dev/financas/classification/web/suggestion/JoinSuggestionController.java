package dev.financas.classification.web.suggestion;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.suggestion.SuggestionsUseCase;
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.ledger.web.transaction.TransactionView;

/**
 * As junções sugeridas (ADR-0014, item 6). Aceitar é {@code POST /api/transactions/{firstId}/join}
 * com {@code otherId = secondId}; "não é a mesma coisa" fica lembrado.
 */
@RestController
@RequestMapping("/api/join-suggestions")
class JoinSuggestionController {

	private final SuggestionsUseCase suggestions;

	JoinSuggestionController(SuggestionsUseCase suggestions) {
		this.suggestions = suggestions;
	}

	/**
	 * @param first      a que fica ao juntar
	 * @param firstName  o nome mostrado da que fica (a resolução, não o texto do banco)
	 * @param secondName o nome mostrado da outra
	 */
	record JoinSuggestionView(String signature, JoinSuggestions.Kind kind, TransactionView first, String firstName,
			TransactionView second, String secondName) {
	}

	record DismissRequest(@Nullable String signature) {
	}

	@GetMapping
	List<JoinSuggestionView> list() {
		return suggestions.joins()
			.stream()
			.map(j -> new JoinSuggestionView(j.suggestion().signature(), j.suggestion().kind(),
					TransactionView.of(j.suggestion().first()), j.firstName(), TransactionView.of(j.suggestion().second()),
					j.secondName()))
			.toList();
	}

	@PostMapping("/dismiss")
	void dismiss(@RequestBody DismissRequest request) {
		if (request.signature() == null || request.signature().isBlank()) {
			throw new IllegalArgumentException("Informe a sugestão");
		}
		suggestions.dismissJoin(request.signature());
	}
}
