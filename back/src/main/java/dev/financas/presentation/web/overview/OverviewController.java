package dev.financas.presentation.web.overview;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.overview.GetOverviewUseCase;
import dev.financas.application.overview.Overview;

/**
 * Adapter HTTP da visao geral: meses (com os que faltam), "a importar", "a revisar" por
 * mes e numero de regras. A casca do app consulta a cada mudanca (import, revisao).
 */
@RestController
public class OverviewController {

	private final GetOverviewUseCase getOverviewUseCase;

	public OverviewController(GetOverviewUseCase getOverviewUseCase) {
		this.getOverviewUseCase = getOverviewUseCase;
	}

	@GetMapping("/api/overview")
	public Overview overview() {
		return getOverviewUseCase.execute();
	}
}
