package dev.financas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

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
import dev.financas.boot.support.sensors.fixture.application.WholeListRepository;
import dev.financas.boot.support.sensors.fixture.domain.Item;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.payee.Payee;

/**
 * O sensor de leitura completa (ADR-0052, item 1; plano {@code docs/plan/sensores-do-banco.md}, etapa 1): só as
 * classes da lista de exceções chamam uma leitura completa de um port. É um {@code @Test} do JUnit, e não um
 * {@code @ArchTest}, porque o achado vai para o {@link SensorReport} e só reprova com a chave em
 * {@link SensorMode#FAIL}.
 */
class FullReadSensorTest {

	static final String SENSOR = "Leitura completa";

	private static final String PAYEE_REPOSITORY = "dev.financas.classification.application.payee.PayeeRepository";

	/** As classes cujo retorno é uma coleção: o método sem parâmetro que devolve uma delas lê tudo (ADR-0052, item 6). */
	private static final List<Class<?>> COLLECTIONS = List.of(Collection.class, Map.class, Stream.class);

	/**
	 * As exceções legítimas, por "classe.método" de quem chama, cada uma com o motivo. Vazia: nenhuma leitura completa é
	 * legítima (#558; decisão do usuário).
	 */
	static final Map<String, String> EXCEPTIONS = Map.of();

	private static final String FIX = "um método filtrado no port (o filtro no SQL, por ids, por período, por página ou "
			+ "por lote) ou um `exists…` no lugar de `findAll().anyMatch`; exceção não há (#558)";

	private static final Pattern LAMBDA = Pattern.compile("lambda\\$(.+)\\$\\d+");

	/** O código de produção, importado uma vez para os testes desta classe. */
	private static final JavaClasses PRODUCTION = new ClassFileImporter()
		.withImportOption(new ImportOption.DoNotIncludeTests())
		.importPackages("dev.financas");

	@Test
	void onlyTheListedClassesReadAWholePort() {
		JavaClasses production = PRODUCTION;
		assertThat(production.contain(PAYEE_REPOSITORY))
			.as("o port que o sensor conhece existe (renomeou? atualize PAYEE_REPOSITORY)")
			.isTrue();
		assertThat(EXCEPTIONS).as("nenhuma leitura completa é legítima").isEmpty();

		List<Finding> findings = findings(production, EXCEPTIONS);
		SensorReport.instance().report(SENSOR, findings);
		SensorReport.failIfNeeded(SensorMode.FULL_READ, findings);
	}

	@Test
	void theRuleCatchesTheFixtureInFailMode() {
		JavaClasses fixture = fixtureClasses();

		EvaluationResult result = rule(EXCEPTIONS, new ArrayList<>()).evaluate(fixture);
		List<Finding> findings = findings(fixture, EXCEPTIONS);

		assertThat(result.hasViolation()).isTrue();
		assertThat(findings).extracting(Finding::where)
			.anySatisfy(where -> assertThat(where).contains("FullReadFixture.anyNamed"));
		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings))
			.hasMessageContaining("FullReadFixture.anyNamed")
			.hasMessageContaining("PayeeRepository.findAll");
	}

	@Test
	void anyPortMethodWithoutParametersThatReturnsACollectionIsAFullRead() {
		List<Finding> findings = findings(fixtureClasses(), EXCEPTIONS);

		assertThat(findings).extracting(Finding::line)
			.anySatisfy(line -> assertThat(line).contains("WholeListRepository.names"))
			.anySatisfy(line -> assertThat(line).contains("WholeListRepository.byName"))
			.anySatisfy(line -> assertThat(line).contains("WholeListRepository.lazily"))
			.noneSatisfy(line -> assertThat(line).contains("WholeListRepository.named"))
			.noneSatisfy(line -> assertThat(line).contains("WholeListRepository.first"))
			.noneSatisfy(line -> assertThat(line).contains("WholeListRepository.totals"));
		assertThat(findings).extracting(Finding::where)
			.noneSatisfy(where -> assertThat(where).contains("FullReadFixture.limited"));
	}

	@Test
	void anExceptionSilencesTheCaller() {
		JavaClasses fixture = fixtureClasses();

		Map<String, String> exceptions = Map.of(FullReadFixture.class.getName() + ".anyNamed", "fixture",
				FullReadFixture.class.getName() + ".everything", "fixture");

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

		assertThat(report.count()).isEqualTo(findings(fixture, EXCEPTIONS).size());
	}

	/** A fixture e o port que ela chama: sem o port importado, o ArchUnit não sabe que ele é uma interface. */
	private static JavaClasses fixtureClasses() {
		return new ClassFileImporter().importClasses(FullReadFixture.class, PayeeRepository.class, Payee.class,
				WholeListRepository.class, WholeListRepository.Total.class, Item.class);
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
	 * O port da leitura completa que a chamada faz: a interface de {@code ..application..} que declara o método
	 * chamado, de um repositório, sem parâmetro e com uma coleção de entidades ({@code List}, {@code Set}, {@code Map}, {@code Collection},
	 * {@code Stream}) como retorno (ADR-0052, item 6). Vale para o {@code findAll} e para qualquer outro nome.
	 */
	private static Optional<JavaClass> fullReadPort(MethodCallTarget target) {
		if (!target.getRawParameterTypes().isEmpty() || !returnsACollection(target) || !returnsEntities(target)) {
			return Optional.empty();
		}
		JavaClass owner = target.getOwner();
		List<JavaClass> candidates = new ArrayList<>();
		candidates.add(owner);
		candidates.addAll(owner.getAllRawInterfaces());
		candidates.addAll(owner.getAllRawSuperclasses());
		return candidates.stream()
			.filter(JavaClass::isInterface)
			.filter(type -> type.getPackageName().contains(".application"))
			.filter(type -> type.getSimpleName().endsWith("Repository"))
			.filter(type -> type.getMethods()
				.stream()
				.anyMatch(method -> method.getName().equals(target.getName()) && method.getRawParameterTypes().isEmpty()))
			.findFirst();
	}

	/**
	 * A leitura devolve entidades do domínio ({@code List<Account>}), e não um agregado calculado pelo banco
	 * ({@code GROUP BY}, número por chave) nem o que não vem do banco (o catálogo de versões, as falhas em memória):
	 * esses (sem {@code id()}) são limitados pelo que agregam (ADR-0052, item 6; #558).
	 */
	private static boolean returnsEntities(MethodCallTarget target) {
		return target.resolveMember()
			.stream()
			.anyMatch(method -> method.getReturnType()
				.getAllInvolvedRawTypes()
				.stream()
				.anyMatch(type -> type.getPackageName().contains(".domain") && hasId(type)));
	}

	/** A entidade tem identidade ({@code id()}); o agregado do banco ({@code Tally}) é só valor. */
	private static boolean hasId(JavaClass type) {
		return type.getAllMethods().stream().anyMatch(method -> method.getName().equals("id")
				&& method.getRawParameterTypes().isEmpty());
	}

	private static boolean returnsACollection(MethodCallTarget target) {
		JavaClass returned = target.getRawReturnType();
		return COLLECTIONS.stream().anyMatch(returned::isAssignableTo);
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
