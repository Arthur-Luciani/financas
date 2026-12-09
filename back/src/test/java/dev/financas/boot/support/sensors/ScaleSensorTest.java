package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteDataSource;

import dev.financas.boot.support.sensors.ScaleSensor.History;
import dev.financas.boot.support.sensors.ScaleSensor.Measure;

/**
 * Os sensores de escala provam que detectam (ADR-0052, item 3), no modo falha: as rotas de um controlador de fixture
 * rodam sobre um banco com um mês e sobre um com doze, pedindo o mesmo mês. A que lê a tabela inteira dá achado de
 * linhas; a que faz uma consulta por item, de comandos; a que filtra pelo período, nenhum.
 */
class ScaleSensorTest {

	private static final YearMonth ASKED = YearMonth.of(2026, 9);

	/** O orçamento da fixture: o que cada rota faz com pouco histórico. */
	private static final Map<String, Long> BUDGET = Map.of(FixtureController.WHOLE_TABLE, 1L,
			FixtureController.ONE_PER_ITEM, 4L, FixtureController.BY_PERIOD, 1L);

	@Test
	void theRoutesThatGrowWithTheHistoryAreFindings(@TempDir Path folder) throws IOException {
		SensorReport report = new SensorReport(folder.resolve("resumo.md"));
		ScaleSensor sensor = new ScaleSensor(report);

		assertThat(sensor.measured(History.FEW, measure(database(folder, "pouco", 1)), BUDGET)).as("falta a outra medida")
			.isEmpty();
		assertThat(Files.readString(folder.resolve("resumo.md"), StandardCharsets.UTF_8))
			.as("a seção diz que só uma medida rodou")
			.contains("## Escala (0)")
			.contains("Só rodou a medida com pouco histórico");
		List<Finding> findings = sensor.measured(History.MANY, measure(database(folder, "muito", 12)), BUDGET);

		assertThat(findings).extracting(Finding::where)
			.as("a rota que filtra pelo período não cresce")
			.doesNotContain(FixtureController.BY_PERIOD);
		assertThat(findings).filteredOn(finding -> finding.where().equals(FixtureController.WHOLE_TABLE))
			.singleElement()
			.satisfies(finding -> assertThat(finding.what()).isEqualTo(
					"linhas lidas: 3 com pouco histórico, 36 com muito (leitura sem limite)"));
		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("[Escala] " + FixtureController.WHOLE_TABLE + ": linhas lidas")
			.hasMessageContaining(ScaleSensor.ROWS_FIX)
			.hasMessageContaining("[Escala] " + FixtureController.ONE_PER_ITEM
					+ ": comandos: 4 com pouco histórico, 37 com muito (N+1)")
			.hasMessageContaining(ScaleSensor.COMMANDS_FIX);

		String text = Files.readString(folder.resolve("resumo.md"), StandardCharsets.UTF_8);
		assertThat(text).contains("## Escala (3)")
			.contains("| Rota | Comandos (pouco) | Comandos (muito) | Linhas (pouco) | Linhas (muito) | Orçamento |")
			.contains("| `" + FixtureController.BY_PERIOD + "` | 1 | 1 | 3 | 3 | 1 |")
			.contains("| `" + FixtureController.WHOLE_TABLE + "` | 1 | 1 | 3 | **36** | 1 |")
			.doesNotContain("Só rodou");
	}

	@Test
	void aRouteOverItsBudgetOrWithoutOneIsAFindingEvenIfItDoesNotGrow() {
		Map<String, Measure> same = Map.of("GET /a", new Measure(3, 5), "GET /b", new Measure(2, 5),
				"GET /c", new Measure(1, 5));

		List<Finding> findings = ScaleSensor.findings(same, same, Map.of("GET /a", 2L, "GET /b", 2L));

		assertThat(findings).extracting(Finding::where, Finding::what)
			.containsExactlyInAnyOrder(
					org.assertj.core.groups.Tuple.tuple("GET /a", "comandos: 3, acima do orçamento de 2"),
					org.assertj.core.groups.Tuple.tuple("GET /c", "sem orçamento de comandos (executou 1)"));
		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, findings)).isInstanceOf(AssertionError.class)
			.hasMessageContaining("[Escala] GET /a: comandos: 3, acima do orçamento de 2")
			.hasMessageContaining(ScaleSensor.BUDGET_FIX);
		assertThat(ScaleSensor.findings(same, same, Map.of("GET /a", 3L, "GET /b", 2L, "GET /c", 1L))).isEmpty();
	}

	@Test
	void aRouteWithAStatedReasonMayReadMoreRowsButNeverMoreCommands() {
		Map<String, Measure> few = Map.of("GET /a", new Measure(2, 5), "GET /b", new Measure(2, 5));
		Map<String, Measure> many = Map.of("GET /a", new Measure(2, 9), "GET /b", new Measure(3, 9));
		Map<String, Long> budget = Map.of("GET /a", 2L, "GET /b", 3L);

		List<Finding> findings = ScaleSensor.findings(few, many, budget, Map.of("GET /a", "uma página"));

		assertThat(findings).extracting(Finding::where, Finding::what)
			.containsExactlyInAnyOrder(
					org.assertj.core.groups.Tuple.tuple("GET /b", "comandos: 2 com pouco histórico, 3 com muito (N+1)"),
					org.assertj.core.groups.Tuple.tuple("GET /b", "linhas lidas: 5 com pouco histórico, 9 com muito (leitura sem limite)"));
	}

	@Test
	void bothMeasuresHaveTheSameRoutes() {
		assertThatThrownBy(() -> ScaleSensor.findings(Map.of("GET /a", new Measure(1, 1)),
				Map.of("GET /b", new Measure(1, 1)), Map.of()))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("rotas diferentes");
	}

	/** Um banco com {@code months} meses de movimento, o último deles o pedido: três por mês. */
	private static JdbcClient database(Path folder, String name, int months) {
		SQLiteDataSource raw = new SQLiteDataSource();
		raw.setUrl("jdbc:sqlite:" + folder.resolve(name + ".db"));
		JdbcClient jdbc = JdbcClient.create(JdbcObserver.wrap(raw, new QueryPlanSensor()));
		jdbc.sql("CREATE TABLE movement (id INTEGER PRIMARY KEY, day TEXT NOT NULL, amount TEXT NOT NULL)").update();
		jdbc.sql("CREATE INDEX movement_day ON movement (day)").update();
		for (int back = 0; back < months; back++) {
			YearMonth month = ASKED.minusMonths(back);
			for (int day = 1; day <= 3; day++) {
				jdbc.sql("INSERT INTO movement (day, amount) VALUES (?, ?)").params(month.atDay(day).toString(), "-10.00")
					.update();
			}
		}
		return jdbc;
	}

	/** Cada rota do controlador numa unidade de trabalho, como a requisição de um fluxo. */
	private static Map<String, Measure> measure(JdbcClient jdbc) {
		FixtureController controller = new FixtureController(jdbc);
		Map<String, Measure> byRoute = new LinkedHashMap<>();
		byRoute.put(FixtureController.WHOLE_TABLE, inAUnit(FixtureController.WHOLE_TABLE, controller::wholeTable));
		byRoute.put(FixtureController.ONE_PER_ITEM, inAUnit(FixtureController.ONE_PER_ITEM, controller::onePerItem));
		byRoute.put(FixtureController.BY_PERIOD, inAUnit(FixtureController.BY_PERIOD, controller::byPeriod));
		return byRoute;
	}

	private static Measure inAUnit(String route, Consumer<YearMonth> handler) {
		WorkUnit unit = WorkUnit.open(route);
		try {
			handler.accept(ASKED);
		}
		finally {
			unit.close();
		}
		return Measure.of(unit);
	}

	/** O controlador de fixture: três jeitos de responder o mês pedido. */
	private record FixtureController(JdbcClient jdbc) {

		static final String WHOLE_TABLE = "GET /fixture/tabela-inteira";

		static final String ONE_PER_ITEM = "GET /fixture/uma-por-item";

		static final String BY_PERIOD = "GET /fixture/pelo-periodo";

		/** Lê a tabela inteira e filtra o mês em Java. */
		List<String> wholeTable(YearMonth month) {
			return jdbc.sql("SELECT day FROM movement").query(String.class).list()
				.stream()
				.filter(day -> YearMonth.parse(day.substring(0, 7)).equals(month))
				.toList();
		}

		/** Lê os ids de tudo e busca cada um. */
		List<String> onePerItem(YearMonth month) {
			return jdbc.sql("SELECT id FROM movement").query(Long.class).list()
				.stream()
				.map(id -> jdbc.sql("SELECT day FROM movement WHERE id = ?").param(id).query(String.class).single())
				.filter(day -> YearMonth.parse(day.substring(0, 7)).equals(month))
				.toList();
		}

		/** Filtra o mês no SQL. */
		List<String> byPeriod(YearMonth month) {
			return jdbc.sql("SELECT day FROM movement WHERE day >= ? AND day <= ?")
				.params(month.atDay(1).toString(), month.atEndOfMonth().toString())
				.query(String.class)
				.list();
		}

	}

}
