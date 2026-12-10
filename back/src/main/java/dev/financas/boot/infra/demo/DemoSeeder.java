package dev.financas.boot.infra.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.demo.SeedDemoUseCase;
import dev.financas.boot.infra.events.EventWorkGate;

/**
 * Semeia a demonstração na subida (ADR-0024, item 3). Só existe no perfil {@code demo}, e o caso de uso só
 * semeia num banco recém-criado.
 */
@Component
@Profile(DemoEnvironment.PROFILE)
public class DemoSeeder implements ApplicationRunner {

	private final SeedDemoUseCase seed;

	private final EventWorkGate gate;

	public DemoSeeder(SeedDemoUseCase seed, EventWorkGate gate) {
		this.seed = seed;
		this.gate = gate;
	}

	/**
	 * A carga é o único gravador enquanto roda: o trabalho em segundo plano que os eventos dela disparam (CNPJ, pedidos)
	 * espera ela terminar. Sem isso, os dois disputavam o lock do SQLite e a carga podia estourar o
	 * {@code busy_timeout} com {@code SQLITE_BUSY} (#604).
	 */
	@Override
	public void run(ApplicationArguments args) {
		gate.close();
		try {
			seed.seedIfEmpty();
		}
		finally {
			gate.open();
		}
	}
}
