package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.application.company.CompanyRegistry;
import dev.financas.classification.application.company.ConsultCompaniesUseCase;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;

/**
 * A rodada da consulta de CNPJ (ADR-0041, item 2), chamada direto pelo caso de uso com um registro falso: o que
 * consulta, o que guarda, o que nunca volta e o que a indisponibilidade interrompe. Nunca a BrasilAPI de verdade.
 */
@Import(ConsultCompaniesFlowTest.FakeConfig.class)
class ConsultCompaniesFlowTest extends ClassificationFlowTest {

	private static final String OK_1 = "11222333000181";

	private static final String OK_2 = "11222333000262";

	private static final String GONE = "22333444000155";

	private static final String FLAKY = "33444555000122";

	private static final String AFTER = "44555666000199";

	static final class FakeRegistry implements CompanyRegistry {

		final Map<String, Lookup> answers = new HashMap<>();

		final List<String> asked = new ArrayList<>();

		@Override
		public Lookup lookup(String cnpj) {
			asked.add(cnpj);
			Lookup answer = answers.get(cnpj);
			return answer != null ? answer
					: new Lookup.Found(new Company(cnpj, "FANTASIA " + cnpj, "RAZAO " + cnpj, "5611203"));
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
	ConsultCompaniesUseCase consult;

	@Autowired
	CompanyEntryRepository entries;

	@Autowired
	JdbcClient jdbc;

	private long payee(long account, String name, String document, String date) {
		var tx = record(account, "-10.00", date, "PIX", "PIX ENVIADO",
				Map.of("name", name, "document", document, "personType", "COMPANY"));
		return api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok().get("batchId").asLong();
	}

	@Test
	void consultsOnlyFullCnpjsOnceKeepsNotFoundAndStopsWhenUnavailable() {
		long checking = checking("Conta CNPJ");
		payee(checking, "Empresa Um", OK_1, "2026-08-01");
		payee(checking, "Empresa Dois", OK_2, "2026-08-02");
		payee(checking, "Empresa Sumida", GONE, "2026-08-03");
		payee(checking, "Empresa Instável", FLAKY, "2026-08-04");
		payee(checking, "Empresa Depois", AFTER, "2026-08-05");
		payee(checking, "Pessoa", "12345678909", "2026-08-06");
		payee(checking, "Mascarada", "***456789**", "2026-08-07");
		registry.answers.put(GONE, new CompanyRegistry.Lookup.NotFound());
		registry.answers.put(FLAKY, new CompanyRegistry.Lookup.Unavailable("fora do ar"));

		ConsultCompaniesUseCase.Round first = consult.round();

		assertThat(first.stoppedBy()).isEqualTo("fora do ar");
		assertThat(first.consulted()).isEqualTo(3);
		assertThat(registry.asked).containsExactly(OK_1, OK_2, GONE, FLAKY).doesNotContain(AFTER);
		assertThat(entries.consulted()).containsExactlyInAnyOrder(OK_1, OK_2, GONE);
		assertThat(entries.findAll()).filteredOn(e -> e.cnpj().equals(GONE)).singleElement()
			.satisfies(e -> assertThat(e.found()).isEmpty());
		assertThat(entries.findAll()).filteredOn(e -> e.cnpj().equals(OK_1)).singleElement()
			.satisfies(e -> assertThat(e.found().orElseThrow().cnaeClass()).isEqualTo("56112"));

		registry.asked.clear();
		registry.answers.remove(FLAKY);
		ConsultCompaniesUseCase.Round second = consult.round();

		assertThat(second.stoppedBy()).isNull();
		assertThat(second.more()).isFalse();
		assertThat(registry.asked).containsExactly(FLAKY, AFTER);
		registry.asked.clear();
		assertThat(consult.round().consulted()).isZero();
		assertThat(registry.asked).isEmpty();
	}

	@Test
	void consultsAtMostThirtyPerRoundAndUndoingABatchDoesNotTouchTheTable() {
		long checking = checking("Conta Muitos");
		long lastBatch = 0;
		for (int i = 0; i < ConsultCompaniesUseCase.MAX_PER_ROUND + 2; i++) {
			lastBatch = payee(checking, "Muitos " + i, "6%013d".formatted(i), "2026-09-01");
		}
		registry.asked.clear();
		int before = entries.consulted().size();

		ConsultCompaniesUseCase.Round round = consult.round();

		assertThat(round.consulted()).isEqualTo(ConsultCompaniesUseCase.MAX_PER_ROUND);
		assertThat(round.more()).isTrue();
		assertThat(entries.consulted()).hasSize(before + ConsultCompaniesUseCase.MAX_PER_ROUND);
		int rows = jdbc.sql("SELECT COUNT(*) FROM company").query(Integer.class).single();
		undo(lastBatch).ok();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM company").query(Integer.class).single()).isEqualTo(rows);
		CompanyEntry any = entries.findAll().getFirst();
		assertThat(any.consultedAt()).isNotNull();
	}
}
