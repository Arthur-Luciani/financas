package dev.financas.boot.infra.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.demo.SeedDemoUseCase;

/**
 * Semeia a demonstração na subida (ADR-0024, item 3). Só existe no perfil {@code demo}, e o caso de uso só
 * semeia num banco recém-criado.
 */
@Component
@Profile(DemoEnvironment.PROFILE)
public class DemoSeeder implements ApplicationRunner {

	private final SeedDemoUseCase seed;

	public DemoSeeder(SeedDemoUseCase seed) {
		this.seed = seed;
	}

	@Override
	public void run(ApplicationArguments args) {
		seed.seedIfEmpty();
	}
}
