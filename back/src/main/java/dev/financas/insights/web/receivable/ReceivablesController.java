package dev.financas.insights.web.receivable;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.receivable.GetReceivablesUseCase;
import dev.financas.insights.application.receivable.GetReceivablesUseCase.Receivables;

/** Quem deve ao usuário (o bloco "A receber" do Início). */
@RestController
class ReceivablesController {

	private final GetReceivablesUseCase receivables;

	ReceivablesController(GetReceivablesUseCase receivables) {
		this.receivables = receivables;
	}

	@GetMapping("/api/receivables")
	Receivables receivables() {
		return receivables.receivables();
	}
}
