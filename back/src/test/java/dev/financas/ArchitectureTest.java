package dev.financas;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.List;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Regras de arquitetura do Cofre (ADR-0015, item 4): o domínio puro, os ports na aplicação e as
 * dependências entre os contextos. Um contexto ou camada sem classes passa
 * ({@code allowEmptyShould}).
 */
@AnalyzeClasses(packages = "dev.financas", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

	private static final List<String> CONTEXTS = List.of("ledger", "classification", "sources", "insights",
			"history", "boot");

	private static final String DOMAIN = "dev.financas.[ledger|classification|sources|insights|history|boot].domain..";

	private static final String APPLICATION = "dev.financas.[ledger|classification|sources|insights|history|boot].application..";

	@ArchTest
	static final ArchRule domainIsPureJava = noClasses().that()
		.resideInAPackage(DOMAIN)
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("org.springframework..", "java.sql..", "javax.sql..", "com.fasterxml.jackson..",
				"tools.jackson..", "..infra..", "..web..")
		.allowEmptyShould(true)
		.because("o domínio é Java puro (CLAUDE.md)");

	@ArchTest
	static final ArchRule applicationDoesNotKnowInfraNorWeb = noClasses().that()
		.resideInAPackage(APPLICATION)
		.should()
		.dependOnClassesThat()
		.resideInAnyPackage("..infra..", "..web..")
		.allowEmptyShould(true)
		.because("application define os ports e a infra os implementa");

	@ArchTest
	static final ArchRule ledgerDependsOnlyOnHistory = contextMayOnlyUse("ledger", "history");

	@ArchTest
	static final ArchRule historyDependsOnNoOtherContext = contextMayOnlyUse("history");

	@ArchTest
	static final ArchRule classificationUsesLedger = contextMayOnlyUse("classification", "ledger", "history");

	@ArchTest
	static final ArchRule sourcesUseLedger = contextMayOnlyUse("sources", "ledger", "history");

	@ArchTest
	static final ArchRule insightsReadLedgerAndClassification = contextMayOnlyUse("insights", "ledger",
			"classification", "history");

	/** O contexto só pode depender dos contextos permitidos; {@code boot} monta tudo e ninguém depende dele. */
	private static ArchRule contextMayOnlyUse(String context, String... allowed) {
		String[] forbidden = CONTEXTS.stream()
			.filter(other -> !other.equals(context) && !List.of(allowed).contains(other))
			.map(other -> "dev.financas." + other + "..")
			.toArray(String[]::new);
		return noClasses().that()
			.resideInAPackage("dev.financas." + context + "..")
			.should()
			.dependOnClassesThat()
			.resideInAnyPackage(forbidden)
			.allowEmptyShould(true)
			.because("dependências entre contextos do ADR-0015, item 4");
	}
}
