package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.application.company.CompanyRegistry;
import dev.financas.classification.domain.company.Company;

/**
 * O trabalhador do CNPJ ligado (ADR-0043): criar um favorecido com CNPJ grava a resposta logo, sem esperar relógio.
 * Registro falso; nunca a BrasilAPI de verdade.
 */
@Import(CompanyWorkerFlowTest.FakeConfig.class)
@TestPropertySource(properties = "cofre.cnpj.enabled=true")
class CompanyWorkerFlowTest extends ClassificationFlowTest {

	private static final String CNPJ = "11222333000181";

	static final class FakeRegistry implements CompanyRegistry {

		final List<String> asked = new CopyOnWriteArrayList<>();

		@Override
		public Lookup lookup(String cnpj) {
			asked.add(cnpj);
			return new Lookup.Found(new Company(cnpj, "FANTASIA " + cnpj, "RAZAO " + cnpj, "5611203"));
		}
	}

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeRegistry fakeRegistry() {
			return new FakeRegistry();
		}
	}

	@Autowired
	FakeRegistry registry;

	@Autowired
	CompanyEntryRepository entries;

	@Test
	void aNewPayeeWithACnpjIsConsultedRightAway() throws InterruptedException {
		long checking = checking("Conta Worker");
		var tx = record(checking, "-10.00", "2026-08-01", "PIX", "PIX ENVIADO",
				Map.of("name", "Empresa Evento", "document", CNPJ, "personType", "COMPANY"));
		api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok();

		long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
		while (!entries.consulted().contains(CNPJ) && System.nanoTime() < deadline) {
			Thread.sleep(50);
		}

		assertThat(entries.consulted()).contains(CNPJ);
		assertThat(registry.asked).containsExactly(CNPJ);
	}
}
