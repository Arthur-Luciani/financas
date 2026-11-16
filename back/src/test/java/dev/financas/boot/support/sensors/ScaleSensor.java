package dev.financas.boot.support.sensors;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Os sensores de escala (ADR-0052, item 1: comandos e linhas por rota; Mihalcea, Nygard, Winand): as rotas quentes
 * medidas com pouco e com muito histórico fora do período pedido. A rota que executa mais comandos com muito histórico
 * é o N+1 que o teste com pouco dado não vê; a que lê mais linhas, a leitura sem limite. E cada rota tem um
 * orçamento fixo de comandos (#558): uma consulta a mais reprova mesmo sem crescer com o histórico, e a rota sem
 * orçamento também. A tabela de todas as medidas vai para o relatório.
 *
 * Cada medida sai de uma classe de fluxo com o seu banco (o {@code ScaleFlowTest} e o {@code ScaleManyFlowTest}): a que
 * terminar por último compara as duas ({@link #measured}).
 */
public final class ScaleSensor {

	/** O nome do sensor, a seção do relatório. */
	public static final String NAME = "Escala";

	static final String COMMANDS_FIX = "busque em lote (uma consulta com `IN` ou junção, não uma por item)";

	static final String ROWS_FIX = "filtre no SQL pelo período ou pelos ids";

	static final String BUDGET_FIX = "tire a consulta que sobrou (busque em lote, reuse a leitura); só se ela for "
			+ "necessária, suba o orçamento da rota no ScaleFlowTest, dizendo o motivo no PR";

	/** As duas medidas: com pouco histórico e com muito, pedindo o mesmo período. */
	public enum History {
		FEW, MANY
	}

	/** O que uma rota fez numa unidade de trabalho: quantos comandos executou e quantas linhas leu. */
	public record Measure(long commands, long rows) {

		public static Measure of(WorkUnit unit) {
			return new Measure(unit.executions().size(), unit.rowsRead());
		}

	}

	private static final ScaleSensor INSTANCE = new ScaleSensor(SensorReport.instance());

	private final SensorReport report;

	private final Map<History, Map<String, Measure>> measures = new EnumMap<>(History.class);

	public ScaleSensor(SensorReport report) {
		this.report = report;
	}

	/** O sensor da execução, que escreve no relatório dela. */
	public static ScaleSensor instance() {
		return INSTANCE;
	}

	/**
	 * Uma das medidas terminou (as rotas na ordem em que rodaram). Quando as duas estão aqui, compara, manda os achados
	 * e a tabela para o relatório e devolve os achados (vazio enquanto falta a outra).
	 */
	public synchronized List<Finding> measured(History history, Map<String, Measure> byRoute,
			Map<String, Long> budget) {
		return measured(history, byRoute, budget, Map.of());
	}

	/**
	 * Como {@link #measured(History, Map, Map)}, com as rotas cujas linhas podem crescer com o histórico, cada uma com o
	 * motivo (a janela fixa de uma tela, o agregado por mês: o que ela devolve é limitado pelo que agrega).
	 */
	public synchronized List<Finding> measured(History history, Map<String, Measure> byRoute,
			Map<String, Long> budget, Map<String, String> rowsMayGrow) {
		measures.put(history, new LinkedHashMap<>(byRoute));
		if (measures.size() < History.values().length) {
			// a seção aparece já, para a medida que não rodar (a classe filtrada, a que reprovou) não passar calada
			report.detail(NAME, "Só rodou a medida com " + (history == History.FEW ? "pouco" : "muito")
					+ " histórico: sem a outra (`ScaleFlowTest` e `ScaleManyFlowTest`), não há comparação.");
			report.report(NAME, List.of());
			return List.of();
		}
		Map<String, Measure> few = measures.get(History.FEW);
		Map<String, Measure> many = measures.get(History.MANY);
		List<Finding> findings = findings(few, many, budget, rowsMayGrow);
		report.detail(NAME, table(few, many, budget));
		report.report(NAME, findings);
		return findings;
	}

	/** Os achados, sem rota que possa ler mais linhas com o histórico. */
	static List<Finding> findings(Map<String, Measure> few, Map<String, Measure> many, Map<String, Long> budget) {
		return findings(few, many, budget, Map.of());
	}

	/**
	 * Os achados: um por rota e por medida que cresceu com o histórico, e um por rota acima do orçamento de comandos (ou
	 * sem orçamento). As duas medidas têm de ter as mesmas rotas.
	 *
	 * @param budget os comandos que cada rota pode executar, no máximo
	 * @param rowsMayGrow as rotas cujas linhas podem crescer com o histórico, com o motivo de cada uma
	 */
	static List<Finding> findings(Map<String, Measure> few, Map<String, Measure> many, Map<String, Long> budget,
			Map<String, String> rowsMayGrow) {
		requireSameRoutes(few, many);
		List<Finding> findings = new ArrayList<>();
		few.forEach((route, small) -> {
			Measure large = Objects.requireNonNull(many.get(route));
			Long allowed = budget.get(route);
			long most = small.commands(); // o que cresce com o histórico é outro achado (N+1)
			if (allowed == null) {
				findings.add(new Finding(NAME, route, "sem orçamento de comandos (executou " + most + ")",
						"fixe o orçamento da rota no ScaleFlowTest"));
			}
			else if (most > allowed) {
				findings.add(new Finding(NAME, route, "comandos: " + most + ", acima do orçamento de " + allowed,
						BUDGET_FIX));
			}
			if (large.commands() > small.commands()) {
				findings.add(new Finding(NAME, route, "comandos: " + small.commands() + " com pouco histórico, "
						+ large.commands() + " com muito (N+1)", COMMANDS_FIX));
			}
			if (large.rows() > small.rows() && !rowsMayGrow.containsKey(route)) {
				findings.add(new Finding(NAME, route, "linhas lidas: " + small.rows() + " com pouco histórico, "
						+ large.rows() + " com muito (leitura sem limite)", ROWS_FIX));
			}
		});
		return findings;
	}

	/** A tabela das medidas de todas as rotas, achado ou não, com o orçamento de comandos de cada uma. */
	static String table(Map<String, Measure> few, Map<String, Measure> many, Map<String, Long> budget) {
		requireSameRoutes(few, many);
		StringBuilder text = new StringBuilder();
		text.append("Medidas por rota, pedindo o mesmo mês com pouco e com muito histórico fora dele:\n\n")
			.append("| Rota | Comandos (pouco) | Comandos (muito) | Linhas (pouco) | Linhas (muito) | Orçamento |\n")
			.append("|---|---:|---:|---:|---:|---:|\n");
		few.forEach((route, small) -> {
			Measure large = Objects.requireNonNull(many.get(route));
			text.append("| `").append(route).append("` | ")
				.append(small.commands()).append(" | ").append(mark(large.commands(), small.commands())).append(" | ")
				.append(small.rows()).append(" | ").append(mark(large.rows(), small.rows())).append(" | ")
				.append(budget.containsKey(route) ? String.valueOf(budget.get(route)) : "—").append(" |\n");
		});
		return text.toString();
	}

	private static void requireSameRoutes(Map<String, Measure> few, Map<String, Measure> many) {
		if (!few.keySet().equals(many.keySet())) {
			throw new IllegalArgumentException("as duas medidas têm rotas diferentes: " + few.keySet() + " e "
					+ many.keySet());
		}
	}

	/** O número da medida com muito histórico, em negrito quando cresceu. */
	private static String mark(long large, long small) {
		return large > small ? "**" + large + "**" : String.valueOf(large);
	}

}
