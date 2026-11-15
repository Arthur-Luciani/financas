package dev.financas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.tngtech.archunit.core.domain.AccessTarget.MethodCallTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;

import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.SensorMode;
import dev.financas.boot.support.sensors.SensorReport;
import dev.financas.boot.support.sensors.fixture.FullReadFixture;
import dev.financas.classification.application.payee.PayeeRepository;

/**
 * O sensor de leitura completa (ADR-0052, item 1; plano {@code docs/plan/sensores-do-banco.md}, etapa 1): só as
 * classes da lista de exceções chamam uma leitura completa de um port. É um {@code @Test} do JUnit, e não um
 * {@code @ArchTest}, porque o achado vai para o {@link SensorReport} e só reprova com a chave em
 * {@link SensorMode#FAIL}.
 */
class FullReadSensorTest {

	static final String SENSOR = "Leitura completa";

	private static final String PAYEE_REPOSITORY = "dev.financas.classification.application.payee.PayeeRepository";

	private static final String COMPANY_NAMES = "dev.financas.classification.application.company.CompanyNames";

	/** Os métodos que leem tudo além do {@code findAll} dos ports: o dono e os nomes. */
	private static final Map<String, Set<String>> OTHER_FULL_READS = Map.of(PAYEE_REPOSITORY, Set.of("payees"),
			COMPANY_NAMES, Set.of("load", "byCnpj", "activityClasses"));

	/**
	 * As exceções legítimas, por "classe.método" de quem chama, cada uma com o motivo. Começa vazia: a #558 decide quem
	 * entra.
	 */
	static final Map<String, String> EXCEPTIONS = Map.of();

	private static final String FIX = "um método filtrado no port (o filtro no SQL), um `exists…` no lugar de "
			+ "`findAll().anyMatch`, ou a entrada na lista de exceções do FullReadSensorTest com o motivo (#558)";

	private static final Pattern LAMBDA = Pattern.compile("lambda\\$(.+)\\$\\d+");

	/** O código de produção, importado uma vez para os testes desta classe. */
	private static final JavaClasses PRODUCTION = new ClassFileImporter()
		.withImportOption(new ImportOption.DoNotIncludeTests())
		.importPackages("dev.financas");

	@Test
	void onlyTheListedClassesReadAWholePort() {
		JavaClasses production = PRODUCTION;
		assertThat(production.contain(PAYEE_REPOSITORY) && production.contain(COMPANY_NAMES))
			.as("as leituras completas que o sensor conhece existem (renomeou? atualize OTHER_FULL_READS)")
			.isTrue();

		List<Finding> findings = findings(production, EXCEPTIONS);
		SensorReport.instance().report(SENSOR, findings);
		SensorReport.failIfNeeded(SensorMode.CURRENT, findings);
	}

	@Test
	void theRuleCatchesTheFixtureInFailMode() {
		JavaClasses fixture = fixtureClasses();

		EvaluationResult result = rule(EXCEPTIONS, new ArrayList<>()).evaluate(fixture);
		List<Finding> findings = findings(fixture, EXCEPTIONS);

		assertThat(result.hasViolation()).isTrue();
		assertThat(findings).singleElement()
			.satisfies(finding -> assertThat(finding.where()).contains("FullReadFixture.anyNamed"));
		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings))
			.hasMessageContaining("FullReadFixture.anyNamed")
			.hasMessageContaining("PayeeRepository.findAll");
	}

	@Test
	void anExceptionSilencesTheCaller() {
		JavaClasses fixture = fixtureClasses();

		Map<String, String> exceptions = Map.of(FullReadFixture.class.getName() + ".anyNamed", "fixture");

		assertThat(findings(fixture, exceptions)).isEmpty();
		assertThat(rule(exceptions, new ArrayList<>()).evaluate(fixture).hasViolation()).isFalse();
	}

	@Test
	void theImplementationsAndThePortItselfDoNotCount() {
		List<Finding> findings = findings(PRODUCTION, EXCEPTIONS);

		assertThat(findings).noneMatch(finding -> finding.where().startsWith("PayeeRepository."))
			.noneMatch(finding -> finding.where().startsWith("JdbcPayeeRepository."))
			.noneMatch(finding -> finding.where().startsWith("RecordingPayeeRepository."))
			.noneMatch(finding -> finding.where().startsWith("CompanyNames.byCnpj"))
			.noneMatch(finding -> finding.where().startsWith("CompanyNames."))
			.noneMatch(finding -> finding.where().startsWith("Reclassifier."))
			.noneMatch(finding -> finding.where().startsWith("EditRulesUseCase.preview"))
			.noneMatch(finding -> finding.where().startsWith("CorrectTransactionUseCase.preview"))
			.noneMatch(finding -> finding.where().startsWith("MigrateFromV0UseCase."))
			.noneMatch(finding -> finding.where().startsWith("TrackedPayees."))
			.noneMatch(finding -> finding.where().startsWith("TrackedAccounts."))
			.noneMatch(finding -> finding.where().startsWith("EditPayeesUseCase."))
			.noneMatch(finding -> finding.where().startsWith("ReceivableAccounts."))
			.noneMatch(finding -> finding.where().startsWith("CoverageReader."))
			.noneMatch(finding -> finding.where().startsWith("SyncApplier."))
			.noneMatch(finding -> finding.where().startsWith("ListPayeesUseCase."))
			.noneMatch(finding -> finding.where().startsWith("EditRulesUseCase."))
			.noneMatch(finding -> finding.where().startsWith("ListAccountsUseCase."))
			.noneMatch(finding -> finding.where().startsWith("SearchTransactionsUseCase."));
	}

	@Test
	void theReportKeepsOneFindingPerCall(@TempDir Path folder) {
		JavaClasses fixture = fixtureClasses();
		SensorReport report = new SensorReport(folder.resolve("resumo.md"));

		report.report(SENSOR, findings(fixture, EXCEPTIONS));
		report.report(SENSOR, findings(fixture, EXCEPTIONS));

		assertThat(report.count()).isEqualTo(1);
	}

	/** A fixture e o port que ela chama: sem o port importado, o ArchUnit não sabe que ele é uma interface. */
	private static JavaClasses fixtureClasses() {
		return new ClassFileImporter().importClasses(FullReadFixture.class, PayeeRepository.class);
	}

	/**
	 * A regra do ArchUnit: nenhuma classe fora das exceções chama uma leitura completa de um port que não é dela. Cada
	 * violação também vira um {@link Finding} em {@code sink}.
	 */
	static ArchRule rule(Map<String, String> exceptions, List<Finding> sink) {
		return ArchRuleDefinition.classes().should(new ArchCondition<JavaClass>("not read a whole port") {
			@Override
			public void check(JavaClass origin, ConditionEvents events) {
				for (JavaMethodCall call : fullReads(origin, exceptions)) {
					sink.add(finding(origin, call));
					events.add(SimpleConditionEvent.violated(call, call.getDescription()));
				}
			}
		}).allowEmptyShould(true).because("ler a tabela inteira para usar uma parte não escala (ADR-0052)");
	}

	/** Os achados das classes dadas, avaliando a regra: um por chamada a uma leitura completa. */
	static List<Finding> findings(JavaClasses classes, Map<String, String> exceptions) {
		List<Finding> findings = new ArrayList<>();
		EvaluationResult result = rule(exceptions, findings).evaluate(classes);
		if (result.hasViolation() == findings.isEmpty()) {
			throw new IllegalStateException("a regra e os achados divergem: " + result.getFailureReport());
		}
		return findings;
	}

	private static Finding finding(JavaClass origin, JavaMethodCall call) {
		MethodCallTarget target = call.getTarget();
		String className = origin.getName().substring(origin.getPackageName().length() + 1);
		return new Finding(SENSOR, className + "." + callerName(call) + " " + call.getSourceCodeLocation(),
				"chama " + target.getOwner().getSimpleName() + "." + target.getName() + "(), que lê a tabela inteira",
				FIX);
	}

	private static List<JavaMethodCall> fullReads(JavaClass origin, Map<String, String> exceptions) {
		List<JavaMethodCall> calls = new ArrayList<>();
		for (JavaMethodCall call : origin.getMethodCallsFromSelf()) {
			Optional<JavaClass> port = fullReadPort(call.getTarget());
			if (port.isEmpty()) {
				continue;
			}
			boolean fromThePortOrAnImplementation = origin.equals(port.get()) || origin.isAssignableTo(port.get().getName());
			boolean excepted = exceptions.containsKey(origin.getName() + "." + callerName(call));
			if (!fromThePortOrAnImplementation && !excepted) {
				calls.add(call);
			}
		}
		return calls;
	}

	/**
	 * O port da leitura completa que a chamada faz: a interface de {@code ..application..} que declara o
	 * {@code findAll} chamado (pelo tipo da chamada ou por uma interface dele), ou o dono de uma das outras leituras
	 * completas.
	 */
	private static Optional<JavaClass> fullReadPort(MethodCallTarget target) {
		JavaClass owner = target.getOwner();
		List<JavaClass> candidates = new ArrayList<>();
		candidates.add(owner);
		candidates.addAll(owner.getAllRawInterfaces());
		candidates.addAll(owner.getAllRawSuperclasses());
		if (target.getRawParameterTypes().isEmpty()) {
			Optional<JavaClass> other = candidates.stream()
				.filter(type -> OTHER_FULL_READS.getOrDefault(type.getName(), Set.of()).contains(target.getName()))
				.findFirst();
			if (other.isPresent()) {
				return other;
			}
		}
		if (!target.getName().equals("findAll")) {
			return Optional.empty();
		}
		return candidates.stream()
			.filter(JavaClass::isInterface)
			.filter(type -> type.getPackageName().contains(".application"))
			.filter(type -> type.getMethods().stream().anyMatch(method -> method.getName().equals("findAll")))
			.findFirst();
	}

	/**
	 * O método de quem chama; a chamada de dentro de um lambda conta para o método que o declara (o lambda de um
	 * construtor se chama {@code lambda$new$N}, e o construtor, {@code <init>}).
	 */
	private static String callerName(JavaMethodCall call) {
		String name = call.getOrigin().getName();
		Matcher lambda = LAMBDA.matcher(name);
		if (!lambda.matches()) {
			return name;
		}
		return lambda.group(1).equals("new") ? "<init>" : lambda.group(1);
	}

}
