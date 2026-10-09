package dev.financas.boot.web.health;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.boot.application.health.GetHealthUseCase;
import dev.financas.boot.application.health.GetHealthUseCase.Health;

@RestController
@RequestMapping("/api/health")
class HealthController {

	private final GetHealthUseCase getHealth;

	HealthController(GetHealthUseCase getHealth) {
		this.getHealth = getHealth;
	}

	@GetMapping
	Health health() {
		return getHealth.get();
	}
}
