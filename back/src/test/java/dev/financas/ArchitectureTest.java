package dev.financas;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import java.util.List;

import org.springframework.scheduling.annotation.Async;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.event.TransactionalEventListener;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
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

	/** A exceção da demonstração ao Pluggy: só traduz JSON (veja demoNeverTouchesRealDataOrPluggy). */
	private static final String PLUGGY_TRANSLATOR = "dev.financas.sources.infra.pluggy.PluggyTranslator";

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
	static final ArchRule webDoesNotKnowInfra = noClasses().that()
		.resideInAPackage("dev.financas.*.web..")
		.should()
		.dependOnClassesThat()
		.resideInAPackage("..infra..")
		.allowEmptyShould(true)
		.because("web só valida a entrada, chama um caso de uso e serializa a saída (CLAUDE.md)");

	@ArchTest
	static final ArchRule webDoesNotUseRepositories = noClasses().that()
		.resideInAPackage("dev.financas.*.web..")
		.should()
		.dependOnClassesThat()
		.haveSimpleNameEndingWith("Repository")
		.allowEmptyShould(true)
		.because("web chama casos de uso, nunca o repositório (CLAUDE.md)");

	/*
	 * Entre contextos, a infra fala pelos ports da application do outro, nunca pela infra dele. O
	 * PluggyTranslator é a exceção da demonstração, explicada em demoNeverTouchesRealDataOrPluggy.
	 */
	@ArchTest
	static final ArchRule infraDoesNotUseAnotherContextsInfra = slices().matching("dev.financas.(*).infra..")
		.should()
		.notDependOnEachOther()
		.ignoreDependency(resideInAPackage("dev.financas.boot.infra.demo.."),
				name(PLUGGY_TRANSLATOR))
		.allowEmptyShould(true)
		.because("a infra de um contexto usa o outro pelos ports da application dele");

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

	/*
	 * Os pontos que leem a máquina (propriedades da JVM e variáveis de ambiente) são poucos e ficam
	 * enumerados aqui: um novo ponto precisa passar por esta lista, com o motivo (ADR-0024, item 2).
	 */
	@ArchTest
	static final ArchRule onlyKnownClassesReadTheMachine = noClasses().that()
		.doNotHaveFullyQualifiedName("dev.financas.boot.infra.config.CofreDataProperties")
		.and()
		.doNotHaveFullyQualifiedName("dev.financas.sources.infra.pluggy.PluggyProperties")
		// lê só o native.encoding, para decodificar a saída do schtasks
		.and()
		.doNotHaveFullyQualifiedName("dev.financas.boot.infra.update.SchtasksUpdateLauncher")
		.and()
		.resideOutsideOfPackage("dev.financas.boot.infra.demo..")
		.should()
		.callMethodWhere(target(nameMatching("getProperty|getenv"))
			.and(target(owner(describe("System", owner -> owner.isEquivalentTo(System.class))))))
		.allowEmptyShould(true)
		.because("quem lê o user.home e o ambiente fica enumerado: o isolamento da demonstração depende disso");

	/*
	 * O PluggyTranslator é a exceção: só traduz JSON, sem rede, credencial nem arquivo, e a fonte da demonstração o
	 * usa para entregar a vida fictícia no formato do Pluggy (D2).
	 */
	@ArchTest
	static final ArchRule demoNeverTouchesRealDataOrPluggy = noClasses().that()
		.resideInAPackage("..demo..")
		.should()
		.dependOnClassesThat(resideInAPackage("..pluggy..").and(DescribedPredicate.not(name(PLUGGY_TRANSLATOR))))
		.orShould()
		.dependOnClassesThat()
		.resideInAPackage("..migration..")
		.orShould()
		.dependOnClassesThat()
		.haveFullyQualifiedName("dev.financas.boot.infra.config.DatabaseBackup")
		.allowEmptyShould(true)
		.because("a demonstração não tem caminho até o Pluggy, o app antigo nem o backup dos dados reais");

	@ArchTest
	static final ArchRule demoSeedsOnlyThroughUseCases = noClasses().that()
		.resideInAPackage("..demo..")
		.should()
		.dependOnClassesThat()
		.haveSimpleNameEndingWith("Repository")
		.orShould()
		.dependOnClassesThat()
		.haveFullyQualifiedName("org.springframework.jdbc.core.simple.JdbcClient")
		.orShould()
		.dependOnClassesThat()
		.haveFullyQualifiedName("org.springframework.jdbc.core.JdbcTemplate")
		.allowEmptyShould(true)
		.because("a demonstração passa pelos casos de uso de sempre (alterações, soma zero, histórico), nunca por SQL");

	// ---- Eventos de domínio (ADR-0045). Cada regra tem um caso que a viola em archfixtures.eventos (ArchitectureEventsRulesTest).

	private static final String DOMAIN_EVENT = "dev.financas.history.domain.DomainEvent";

	private static final String RAISES = "dev.financas.history.domain.Raises";

	private static final String PUBLISHER = "dev.financas.history.application.DomainEventPublisher";

	private static final String EVENTS_PACKAGE = "dev.financas.boot.infra.events..";

	/** O método que recebe um evento de domínio e é listener (de qualquer tipo). */
	private static final DescribedPredicate<JavaMethod> DOMAIN_EVENT_LISTENER = describe(
			"é listener de um evento de domínio",
			method -> method.getRawParameterTypes().stream().anyMatch(type -> type.isAssignableTo(DOMAIN_EVENT))
					&& (method.isAnnotatedWith(EventListener.class)
							|| method.isAnnotatedWith(TransactionalEventListener.class)));

	@ArchTest
	static final ArchRule domainEventsAreRecordsInTheDomain = classes().that()
		.implement(DOMAIN_EVENT)
		.should()
		.beRecords()
		.andShould()
		.resideInAPackage("..domain..")
		.allowEmptyShould(true)
		.because("o evento é um fato imutável com os dados do que aconteceu (ADR-0045)");

	@ArchTest
	static final ArchRule onlyRepositoriesUseTheDomainEventPublisher = noClasses().that()
		.resideOutsideOfPackage(EVENTS_PACKAGE)
		.and()
		.areNotAssignableTo(PUBLISHER)
		.and(DescribedPredicate.not(describe("é um repositório de application ou infra",
				(JavaClass type) -> type.getSimpleName().endsWith("Repository")
						&& (type.getPackageName().contains(".application") || type.getPackageName().contains(".infra")))))
		.should()
		.dependOnClassesThat()
		.areAssignableTo(PUBLISHER)
		.allowEmptyShould(true)
		.because("quem publica é o repositório que grava, depois do save; caso de uso e web não publicam à mão (ADR-0045)");

	@ArchTest
	static final ArchRule springEventsAndModulithStayInBootInfraEvents = noClasses().that()
		.resideOutsideOfPackage(EVENTS_PACKAGE)
		.should()
		.dependOnClassesThat()
		.haveFullyQualifiedName("org.springframework.context.ApplicationEventPublisher")
		.orShould()
		.dependOnClassesThat()
		.resideInAPackage("org.springframework.modulith..")
		.allowEmptyShould(true)
		.because("o publicador e o registro de publicações são detalhe de boot.infra.events (ADR-0045)");

	@ArchTest
	static final ArchRule domainEventListenersAreAsyncAfterCommitInInfra = com.tngtech.archunit.lang.syntax.ArchRuleDefinition
		.methods()
		.that(DOMAIN_EVENT_LISTENER)
		.should(new ArchCondition<JavaMethod>("ser @TransactionalEventListener (nunca @EventListener puro), @Async com executor nomeado e estar em infra") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				boolean after = method.isAnnotatedWith(TransactionalEventListener.class)
						&& !method.isAnnotatedWith(EventListener.class);
				boolean async = method.tryGetAnnotationOfType(Async.class)
					.map(annotation -> !annotation.value().isBlank())
					.orElse(false);
				boolean infra = method.getOwner().getPackageName().contains(".infra");
				if (!after || !async || !infra) {
					events.add(SimpleConditionEvent.violated(method, method.getFullName()
							+ " precisa de @TransactionalEventListener, @Async(\"executor\") e ficar em infra"));
				}
			}
		})
		.allowEmptyShould(true)
		.because("o listener roda depois do commit e na thread do trabalho (ADR-0045)");

	@ArchTest
	static final ArchRule domainEventListenersDoNotUseRepositories = noClasses().that(describe(
			"têm um listener de evento de domínio",
			(JavaClass type) -> type.getMethods().stream().anyMatch(DOMAIN_EVENT_LISTENER)))
		.should()
		.dependOnClassesThat()
		.haveSimpleNameEndingWith("Repository")
		.allowEmptyShould(true)
		.because("o listener é fino: chama um caso de uso por item, nunca grava (ADR-0045)");

	@ArchTest
	static final ArchRule raisingEntitiesAreInTheDomainWithEqualsAndHashCode = classes().that()
		.implement(RAISES)
		.should()
		.resideInAPackage("..domain..")
		.andShould(declareEqualsAndHashCode())
		.allowEmptyShould(true)
		.because("o histórico compara o antes e o depois por equals, sem a lista de eventos (ADR-0045)");

	@ArchTest
	static final ArchRule everyDomainClassDeclaresEqualsAndHashCode = classes().that()
		.resideInAPackage("..domain..")
		.and(describe("tem estado (de primeiro nível, e não é record, enum, interface, anotação, exceção nem utilitária)",
				ArchitectureTest::hasValueState))
		.should(declareEqualsAndHashCode())
		.allowEmptyShould(true)
		.because("o valor do domínio compara por conteúdo (ADR-0045)");

	static boolean hasValueState(JavaClass type) {
		// Builder e acumulador aninhados (mutáveis, privados) não são valor do domínio: a regra cobre as classes de primeiro nível.
		if (type.getEnclosingClass().isPresent()) {
			return false;
		}
		if (type.isRecord() || type.isEnum() || type.isInterface() || type.isAnnotation() || type.isAnonymousClass()
				|| type.isAssignableTo(Throwable.class)) {
			return false;
		}
		boolean utility = type.getConstructors().stream().allMatch(c -> c.getModifiers().contains(JavaModifier.PRIVATE))
				&& type.getFields().stream().allMatch(f -> f.getModifiers().contains(JavaModifier.STATIC));
		return !utility;
	}

	private static ArchCondition<JavaClass> declareEqualsAndHashCode() {
		return new ArchCondition<>("declarar equals e hashCode") {
			@Override
			public void check(JavaClass type, ConditionEvents events) {
				boolean equals = type.tryGetMethod("equals", Object.class).isPresent();
				boolean hashCode = type.tryGetMethod("hashCode").isPresent();
				if (!equals || !hashCode) {
					events.add(SimpleConditionEvent.violated(type, type.getName() + " não declara equals e hashCode"));
				}
			}
		};
	}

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
