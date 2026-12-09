package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import dev.financas.boot.support.FlowTest;

/**
 * As unidades de trabalho que o {@link SensorsConfig} abre num fluxo (ADR-0052, item 2): a da requisição se chama pelo
 * método e pelo padrão da rota, e a de segundo plano pelo nome do executor do evento.
 */
class SensorsFlowTest extends FlowTest {

	@Autowired
	@Qualifier("eventos-cnpj")
	ThreadPoolTaskExecutor cnpjExecutor;

	@Autowired
	JdbcClient jdbc;

	@Test
	void theRequestUnitIsNamedByTheMethodAndTheRoutePattern() {
		WorkUnit.drainFinished();

		api().get("/api/transactions/{id}", 987654);
		SensorsConfig.awaitRequests(Duration.ofSeconds(5));

		List<WorkUnit> units = WorkUnit.drainFinished();
		assertThat(units).extracting(WorkUnit::name)
			.contains("GET /api/transactions/{id}")
			.doesNotContain("GET /api/transactions/987654");
		WorkUnit unit = units.stream().filter(u -> u.name().equals("GET /api/transactions/{id}")).findFirst().orElseThrow();
		assertThat(unit.executions()).isNotEmpty()
			.allSatisfy(execution -> assertThat(execution.site()).startsWith("dev.financas.")
				.doesNotStartWith("dev.financas.boot.support."));
	}

	@Test
	void theBackgroundUnitIsNamedByTheEventExecutor() throws Exception {
		WorkUnit.drainFinished();

		cnpjExecutor.submit(() -> jdbc.sql("SELECT count(*) FROM account").query(Long.class).single())
			.get(5, TimeUnit.SECONDS);

		// a unidade é entregue no fim da execução, logo depois de o resultado chegar
		List<WorkUnit> units = new ArrayList<>();
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (units.stream().noneMatch(u -> u.name().equals("eventos-cnpj")) && System.nanoTime() < deadline) {
			units.addAll(WorkUnit.drainFinished());
			Thread.sleep(5);
		}
		assertThat(units).filteredOn(u -> u.name().equals("eventos-cnpj"))
			.singleElement()
			.satisfies(unit -> assertThat(unit.executions()).extracting(WorkUnit.Execution::sql)
				.containsExactly("SELECT count(*) FROM account"));
	}

}
