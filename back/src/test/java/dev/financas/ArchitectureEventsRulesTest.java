package dev.financas;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Cada regra de eventos do {@link ArchitectureTest} reprova o caso que a viola (classes em
 * {@code archfixtures.eventos}, fora de {@code dev.financas}, que o ArchitectureTest não analisa), e só ele.
 */
class ArchitectureEventsRulesTest {

	private static JavaClasses fixtures;

	@BeforeAll
	static void importar() {
		fixtures = new ClassFileImporter().importPackages("archfixtures.eventos");
	}

	private static String violations(ArchRule rule) {
		var result = rule.evaluate(fixtures);
		return String.join("\n", result.getFailureReport().getDetails());
	}

	@Test
	void eventoDeDominioPrecisaSerRecordNoDomain() {
		String v = violations(ArchitectureTest.domainEventsAreRecordsInTheDomain);
		assertThat(v).contains("EventoClasse").contains("EventoForaDoDominio").doesNotContain("EventoOk");
	}

	@Test
	void soRepositorioPublica() {
		assertThat(violations(ArchitectureTest.onlyRepositoriesUseTheDomainEventPublisher))
			.contains("CasoDeUsoQuePublica");
	}

	@Test
	void applicationEventPublisherSoEmBootInfraEvents() {
		assertThat(violations(ArchitectureTest.springEventsAndModulithStayInBootInfraEvents))
			.contains("UsaApplicationEventPublisher");
	}

	@Test
	void listenerPrecisaDeCommitAsyncNomeadoEInfra() {
		String v = violations(ArchitectureTest.domainEventListenersAreAsyncAfterCommitInInfra);
		assertThat(v).contains("ListenerEventListenerPuro").contains("ListenerSemExecutor");
		assertThat(v).doesNotContain("ListenerComRepositorio");
	}

	@Test
	void listenerNaoUsaRepositorio() {
		String v = violations(ArchitectureTest.domainEventListenersDoNotUseRepositories);
		assertThat(v).contains("ListenerComRepositorio").doesNotContain("ListenerSemExecutor");
	}

	@Test
	void entidadeComEventosFicaNoDominioComEquals() {
		assertThat(violations(ArchitectureTest.raisingEntitiesAreInTheDomainWithEqualsAndHashCode))
			.contains("RaisesForaDoDominio");
	}

	@Test
	void classeDoDominioComEstadoPrecisaDeEquals() {
		String v = violations(ArchitectureTest.everyDomainClassDeclaresEqualsAndHashCode);
		assertThat(v).contains("ClasseComEstadoSemEquals").doesNotContain("ClasseComEquals");
	}

}
