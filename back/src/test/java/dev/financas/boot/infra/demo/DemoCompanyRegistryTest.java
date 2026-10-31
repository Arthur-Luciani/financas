package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.classification.application.company.CompanyRegistry.Lookup;

/** O cadastro fictício da demonstração responde pelos CNPJs da vida fictícia, sem rede (ADR-0041). */
class DemoCompanyRegistryTest {

	private final Clock clock = Clock.fixed(Instant.parse("2026-10-19T15:00:00Z"), ZoneOffset.UTC);

	@Test
	void answersForTheDemoCnpjsAndNotFoundForTheRest() {
		DemoCompanyRegistry registry = new DemoCompanyRegistry(clock);
		DemoLife life = DemoLife.generate(DemoGateway.SEED, java.time.LocalDate.of(2026, 10, 19));

		var companies = life.registry().companies();
		assertThat(companies).isNotEmpty();
		assertThat(registry.lookup(companies.getFirst().document())).isInstanceOf(Lookup.Found.class);
		assertThat(registry.lookup("99999999000199")).isInstanceOf(Lookup.NotFound.class);
		// pelo menos dois favorecidos na mesma classe de CNAE, para o palpite "mesmo ramo" ter o que mostrar
		assertThat(companies.stream().filter(c -> c.cnae() != null).map(c -> c.cnae().substring(0, 5)).toList())
			.containsOnlyOnce("47717", "47318", "47113")
			.contains("56112", "56112");
	}
}
