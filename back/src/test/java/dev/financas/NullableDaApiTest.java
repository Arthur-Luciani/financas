package dev.financas;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

/**
 * Confere que todo componente de record da API que recebe {@code null} leva
 * {@code @org.jspecify.annotations.Nullable} (ADR-0032, issue #245). Sem a anotação, o componente
 * vira {@code required} e não nulo no {@code contrato/openapi.json} e nos tipos do front, e o
 * {@code tsc} deixa de avisar.
 *
 * <p>
 * "Record da API" é todo record que um {@code @RestController} devolve ou recebe, descendo pelos
 * componentes. A varredura lê o {@code src/main/java} com a API de árvores do javac e olha cada
 * {@code new R(...)}: o argumento que é o literal {@code null}, um {@code ?:} com algum ramo
 * {@code null}, um {@code .orElse(null)} ou uma variável local que, em algum ponto do arquivo,
 * recebeu um desses só passa se o componente correspondente for {@code @Nullable}.
 *
 * <p>
 * Limites: a variável é tratada sem fluxo de controle (conservador: {@code x = null; if (x == null)
 * x = d;} conta como nula); não pega o que vem de parâmetro, campo ou chamada, nem subtipos de um
 * tipo selado devolvido. É a conferência barata dos padrões que o code-review da #235 achou à mão,
 * sem NullAway (452 erros no projeto inteiro, 82 só nos pacotes {@code web} e
 * {@code insights.domain}) nem dependência nova.
 */
class NullableDaApiTest {

	private static final String NULLABLE = "org.jspecify.annotations.Nullable";

	@Test
	void recordsDaApiRecebemNullSoEmComponenteNullable() {
		Set<String> api = apiRecords();
		assertThat(api).as("records encontrados a partir dos controllers").isNotEmpty();

		List<String> violations = violations(sourcesOf(Path.of("src/main/java")), api::contains);

		assertThat(violations).as("record da API que recebe null num componente sem @Nullable").isEmpty();
	}

	@Test
	void reprovaNullEmComponenteSemNullable() {
		List<String> violations = violations(
				List.of(source("x.Resp", """
						package x;
						import java.util.Optional;
						import org.jspecify.annotations.Nullable;
						public record Resp(String a, @Nullable String b,
								String c, String d, String e) {
							static Resp f(Optional<String> o, boolean t) {
								String v = t ? null : "y";
								return new Resp(null, null, t ? "x" : null, o.orElse(null), v);
							}
						}
						""")),
				"x.Resp"::equals);

		assertThat(violations).hasSize(4);
		assertThat(violations).anyMatch(v -> v.contains("Resp.a")).noneMatch(v -> v.contains("Resp.b"));
		assertThat(violations).anyMatch(v -> v.contains("Resp.c"))
			.anyMatch(v -> v.contains("Resp.d"))
			.anyMatch(v -> v.contains("Resp.e"));
	}

	@Test
	void ignoraRecordForaDaApiENullEmComponenteNullable() {
		List<String> violations = violations(List.of(source("x.Dentro", """
				package x;
				public record Dentro(String a) {
					static Dentro f() {
						return new Dentro(null);
					}
				}
				""")), name -> false);

		assertThat(violations).isEmpty();
	}

	/**
	 * Corpo de entrada: a desserialização entrega {@code null} em todo campo que falta no JSON, então
	 * todo componente não primitivo dos records recebidos em {@code @RequestBody} leva {@code @Nullable};
	 * o que é obrigatório quem recusa é o controller ou o caso de uso (#254).
	 */
	@Test
	void recordsDeEntradaTemTodoComponenteNullable() {
		Set<Class<?>> inputs = inputRecords();
		assertThat(inputs).as("records de entrada encontrados a partir dos controllers").isNotEmpty();

		List<String> missing = inputs.stream()
			.flatMap(c -> Stream.of(c.getRecordComponents())
				.filter(rc -> !rc.getType().isPrimitive())
				.filter(rc -> Stream.of(rc.getAnnotatedType().getAnnotations())
					.noneMatch(a -> a.annotationType().getName().equals(NULLABLE)))
				.map(rc -> c.getName() + "." + rc.getName()))
			.sorted()
			.toList();

		assertThat(missing).as("componente de record de entrada sem @Nullable").isEmpty();
	}

	/** Os records recebidos em {@code @RequestBody}, com os que aparecem dentro deles. */
	private static Set<Class<?>> inputRecords() {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
		scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
		Set<String> names = new HashSet<>();
		scanner.findCandidateComponents("dev.financas").forEach(candidate -> {
			if (candidate instanceof AnnotatedBeanDefinition bean) {
				for (Method method : load(bean.getMetadata().getClassName()).getDeclaredMethods()) {
					for (var parameter : method.getParameters()) {
						if (parameter.isAnnotationPresent(RequestBody.class)) {
							collect(parameter.getParameterizedType(), names);
						}
					}
				}
			}
		});
		return names.stream().map(NullableDaApiTest::load).collect(java.util.stream.Collectors.toSet());
	}

	/** Os records que os controllers devolvem ou recebem, com os que aparecem dentro deles. */
	private static Set<String> apiRecords() {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
		scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
		Set<String> found = new HashSet<>();
		scanner.findCandidateComponents("dev.financas").forEach(candidate -> {
			if (candidate instanceof AnnotatedBeanDefinition bean) {
				Class<?> controller = load(bean.getMetadata().getClassName());
				for (Class<?> c = controller; c != null && c != Object.class; c = c.getSuperclass()) {
					for (Method method : c.getDeclaredMethods()) {
						if (!isEndpoint(method)) {
							continue;
						}
						collect(method.getGenericReturnType(), found);
						for (Type parameter : method.getGenericParameterTypes()) {
							collect(parameter, found);
						}
					}
				}
			}
		});
		return found;
	}

	private static boolean isEndpoint(Method method) {
		return Stream.of(method.getAnnotations()).anyMatch(a -> a.annotationType().getSimpleName().endsWith("Mapping"));
	}

	private static void collect(Type type, Set<String> found) {
		switch (type) {
			case Class<?> c when c.isRecord() && c.getName().startsWith("dev.financas.") -> {
				if (found.add(c.getName())) {
					for (RecordComponent component : c.getRecordComponents()) {
						collect(component.getGenericType(), found);
					}
				}
			}
			case ParameterizedType p -> {
				collect(p.getRawType(), found);
				for (Type argument : p.getActualTypeArguments()) {
					collect(argument, found);
				}
			}
			case GenericArrayType a -> collect(a.getGenericComponentType(), found);
			case WildcardType w -> {
				for (Type bound : w.getUpperBounds()) {
					collect(bound, found);
				}
			}
			default -> {
			}
		}
	}

	private static Class<?> load(String name) {
		try {
			return Class.forName(name);
		}
		catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
	}

	private static List<JavaFileObject> sourcesOf(Path root) {
		try (Stream<Path> files = Files.walk(root)) {
			return files.filter(f -> f.toString().endsWith(".java")).map(f -> {
				try {
					return source(root.relativize(f).toString(), f.toString(), Files.readString(f));
				}
				catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}).toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static JavaFileObject source(String qualifiedName, String code) {
		return source(qualifiedName, qualifiedName.replace('.', '/') + ".java", code);
	}

	private static JavaFileObject source(String key, String shown, String code) {
		String path = key.endsWith(".java") ? key : key.replace('.', '/') + ".java";
		return new SimpleJavaFileObject(URI.create("string:///" + path), JavaFileObject.Kind.SOURCE) {
			@Override
			public CharSequence getCharContent(boolean ignoreEncodingErrors) {
				return code;
			}

			@Override
			public String getName() {
				return shown;
			}
		};
	}

	private static List<String> violations(List<JavaFileObject> sources, Predicate<String> isApiRecord) {
		var compiler = ToolProvider.getSystemJavaCompiler();
		var diagnostics = new DiagnosticCollector<JavaFileObject>();
		String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
		try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
			JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics,
					List.of("-proc:none", "-classpath", classpath, "-implicit:none", "-Xlint:none"), null, sources);
			var units = task.parse();
			task.analyze();
			List<String> errors = diagnostics.getDiagnostics()
				.stream()
				.filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
				.map(d -> d.getSource().getName() + ":" + d.getLineNumber() + " " + d.getMessage(null))
				.toList();
			assertThat(errors).as("a varredura precisa compilar as fontes").isEmpty();

			Trees trees = Trees.instance(task);
			Set<Element> nullish = nullishVariables(trees, units);
			List<String> found = new ArrayList<>();
			for (var unit : units) {
				new TreePathScanner<Void, Void>() {
					@Override
					public Void visitNewClass(NewClassTree node, Void unused) {
						Element element = trees.getElement(getCurrentPath());
						if (element instanceof ExecutableElement constructor
								&& element.getKind() == ElementKind.CONSTRUCTOR
								&& element.getEnclosingElement() instanceof TypeElement type
								&& type.getKind() == ElementKind.RECORD
								&& isApiRecord.test(type.getQualifiedName().toString())) {
							List<? extends VariableElement> params = constructor.getParameters();
							for (int i = 0; i < Math.min(params.size(), node.getArguments().size()); i++) {
								ExpressionTree argument = node.getArguments().get(i);
								if (mayBeNull(argument, trees, unit, nullish) && !isNullable(params.get(i))) {
									long line = unit.getLineMap()
										.getLineNumber(trees.getSourcePositions()
											.getStartPosition(unit, argument));
									found.add(unit.getSourceFile().getName() + ":" + line + " — "
											+ type.getSimpleName() + "." + params.get(i).getSimpleName()
											+ " recebe null sem @Nullable");
								}
							}
						}
						return super.visitNewClass(node, null);
					}
				}.scan(unit, null);
			}
			return found;
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean isNullable(VariableElement parameter) {
		return Stream.concat(parameter.getAnnotationMirrors().stream(), parameter.asType().getAnnotationMirrors().stream())
			.anyMatch(a -> a.getAnnotationType().toString().equals(NULLABLE));
	}

	/** Variáveis locais que, na declaração ou numa atribuição, recebem uma expressão que pode ser nula. */
	private static Set<Element> nullishVariables(Trees trees, Iterable<? extends CompilationUnitTree> units) {
		Set<Element> nullish = new HashSet<>();
		boolean grew = true;
		while (grew) {
			grew = false;
			for (var unit : units) {
				var scanner = new TreePathScanner<Void, Set<Element>>() {
					boolean added;

					@Override
					public Void visitVariable(VariableTree node, Set<Element> into) {
						if (node.getInitializer() != null && mayBeNull(node.getInitializer(), trees, unit, into)) {
							added |= into.add(trees.getElement(getCurrentPath()));
						}
						return super.visitVariable(node, into);
					}

					@Override
					public Void visitAssignment(AssignmentTree node, Set<Element> into) {
						if (mayBeNull(node.getExpression(), trees, unit, into)) {
							var target = trees.getElement(new TreePath(getCurrentPath(), node.getVariable()));
							if (target != null) {
								added |= into.add(target);
							}
						}
						return super.visitAssignment(node, into);
					}
				};
				scanner.scan(unit, nullish);
				grew |= scanner.added;
			}
		}
		return nullish;
	}

	private static boolean mayBeNull(Tree tree, Trees trees, CompilationUnitTree unit, Set<Element> nullish) {
		return switch (tree) {
			case LiteralTree l -> l.getKind() == Tree.Kind.NULL_LITERAL;
			case ParenthesizedTree p -> mayBeNull(p.getExpression(), trees, unit, nullish);
			case TypeCastTree c -> mayBeNull(c.getExpression(), trees, unit, nullish);
			case ConditionalExpressionTree c -> mayBeNull(c.getTrueExpression(), trees, unit, nullish)
					|| mayBeNull(c.getFalseExpression(), trees, unit, nullish);
			case IdentifierTree i -> nullish.contains(trees.getElement(trees.getPath(unit, i)));
			case MethodInvocationTree m -> m.getMethodSelect() instanceof MemberSelectTree s
					&& s.getIdentifier().contentEquals("orElse") && m.getArguments().size() == 1
					&& mayBeNull(m.getArguments().get(0), trees, unit, nullish);
			default -> false;
		};
	}

}
