package dev.financas.insights.web.overview;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.overview.GetOverviewUseCase;
import dev.financas.insights.domain.overview.Overview;

/** O "A fazer" e os meses que existem, para a casca do app. */
@RestController
class OverviewController {

	private final GetOverviewUseCase overview;

	OverviewController(GetOverviewUseCase overview) {
		this.overview = overview;
	}

	@GetMapping("/api/overview")
	Overview overview() {
		return overview.overview();
	}
}
