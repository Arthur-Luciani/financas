package dev.financas.boot.support.sensors;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

/**
 * O sensor do plano (ADR-0052, item 1; o {@code EXPLAIN QUERY PLAN} do SQLite): cada comando que lê uma tabela
 * ({@link Sql#isPlanned}) feito dentro de uma {@link WorkUnit} ganha o plano, uma vez por SQL normalizado distinto, na
 * conexão de verdade (sem passar pelo observador). Uma linha do plano {@code SCAN <tabela>} numa tabela que cresce com
 * o histórico ({@link DatabaseTables#GROWING}) é achado: a leitura sem filtro ou o filtro sem índice. O {@code SCAN}
 * de cadastro e o {@code SEARCH} não são. O plano nomeia a tabela pelo apelido quando há um ({@code SCAN e}); o apelido
 * volta à tabela pelo {@code FROM}/{@code JOIN} do próprio SQL.
 */
public final class QueryPlanSensor {

	/** O nome do sensor, a seção do relatório. */
	public static final String NAME = "Plano";

	static final String FIX = "filtre por uma coluna com índice; se o índice falta, migração nova em `db/cofre`";

	static final String NO_PLAN_FIX = "confira o SQL; sem o plano, o sensor não o vê";

	/** A linha do plano que varre uma tabela: {@code SCAN entry}, {@code SCAN e} (o apelido), {@code SCAN e USING …}. */
	private static final Pattern SCAN = Pattern.compile("^SCAN (\\w+)");

	/**
	 * Uma tabela com apelido no SQL: {@code FROM entry e}, {@code JOIN entry AS e}, {@code ,entry e},
	 * {@code UPDATE entry AS e}, {@code INSERT INTO entry AS e}.
	 */
	private static final Pattern ALIAS = Pattern
		.compile("(?i)(?:\\b(?:FROM|JOIN|UPDATE|INTO)\\s+|,\\s*)(\\w+)\\s+(?:AS\\s+)?(\\w+)");

	/** O sensor da execução, que o {@link JdbcObserver} alimenta: o cache vale para a JVM. */
	private static final QueryPlanSensor INSTANCE = new QueryPlanSensor();

	/** O plano de cada SQL normalizado: as varreduras de tabela que cresce, ou o erro de quando ele não rodou. */
	private final Map<String, Plan> plans = new ConcurrentHashMap<>();

	/**
	 * Uma linha {@code SCAN} do plano que varre uma tabela que cresce: o nome que o plano dá (a tabela ou o apelido) e
	 * as tabelas que ele pode ser (mais de uma quando o SQL repete o apelido para tabelas diferentes).
	 */
	record Scan(String line, String name, List<String> tables) {

		Scan {
			tables = List.copyOf(tables);
		}

		/** A linha do plano e, se ela dá o apelido, a tabela. */
		String describe() {
			if (tables.equals(List.of(name))) {
				return "`" + line + "`";
			}
			return "`" + line + "` (" + tables.stream().map(table -> "`" + table + "`").collect(Collectors.joining(" ou "))
					+ (tables.size() > 1 ? ": o SQL repete o apelido" : "") + ")";
		}

	}

	/** O plano de um comando: as varreduras de tabela que cresce, ou por que não houve plano. */
	record Plan(List<Scan> scans, @Nullable String error) {

		Plan {
			scans = List.copyOf(scans);
		}

	}

	/** Um sensor com o cache dele (o autoteste, com um banco próprio). */
	public QueryPlanSensor() {
	}

	/** O sensor da execução. */
	public static QueryPlanSensor instance() {
		return INSTANCE;
	}

	/**
	 * O comando vai rodar dentro de uma unidade: se ele lê uma tabela e o SQL ainda não tem plano, roda o
	 * {@code EXPLAIN QUERY PLAN} na conexão de verdade. Primeiro sem os parâmetros (o SQLite trata o que falta como
	 * {@code NULL}, e o plano não depende dele); se o driver recusar, com os que o observador guardou. O plano que
	 * não rodou é tentado de novo na próxima vez (o erro pode ser passageiro, como o banco ocupado).
	 */
	void explain(Connection real, String sql, List<@Nullable Object> parameters) {
		if (!Sql.isPlanned(sql)) {
			return;
		}
		String key = Sql.normalize(sql);
		Plan known = plans.get(key);
		if (known == null || known.error() != null) {
			plans.put(key, plan(real, sql, parameters));
		}
	}

	/** Os achados da unidade: um por {@code SCAN} de tabela que cresce, por SQL e por onde. */
	public List<Finding> findings(WorkUnit unit) {
		Set<Finding> findings = new LinkedHashSet<>();
		for (WorkUnit.Execution execution : unit.executions()) {
			Plan plan = plans.get(execution.normalizedSql());
			if (plan == null) {
				continue;
			}
			String where = unit.name() + ", " + execution.site();
			if (plan.error() != null) {
				findings.add(new Finding(NAME, where, "o `EXPLAIN QUERY PLAN` não rodou (" + plan.error() + ") em `"
						+ execution.normalizedSql() + "`", NO_PLAN_FIX));
			}
			for (Scan scan : plan.scans()) {
				findings.add(new Finding(NAME, where, scan.describe() + " em `" + execution.normalizedSql() + "`", FIX));
			}
		}
		return List.copyOf(findings);
	}

	/** O plano, sem deixar escapar exceção: o comando de verdade roda depois, e o sensor não muda o que ele faz. */
	private static Plan plan(Connection real, String sql, List<@Nullable Object> parameters) {
		try {
			return new Plan(scans(sql, run(real, sql, List.of())), null);
		}
		catch (SQLException | RuntimeException withoutParameters) {
			try {
				return new Plan(scans(sql, run(real, sql, parameters)), null);
			}
			catch (SQLException | RuntimeException e) {
				return new Plan(List.of(), String.valueOf(e.getMessage()));
			}
		}
	}

	/** As linhas {@code SCAN} de tabela que cresce, pelo nome ou pelo apelido que o SQL dá a ela. */
	static List<Scan> scans(String sql, List<String> lines) {
		Map<String, Set<String>> aliases = new HashMap<>();
		Matcher alias = ALIAS.matcher(sql);
		while (alias.find()) {
			aliases.computeIfAbsent(alias.group(2).toLowerCase(Locale.ROOT), name -> new LinkedHashSet<>())
				.add(alias.group(1).toLowerCase(Locale.ROOT));
		}
		List<Scan> scans = new ArrayList<>();
		for (String line : lines) {
			Matcher scan = SCAN.matcher(line);
			if (!scan.find()) {
				continue;
			}
			String name = scan.group(1).toLowerCase(Locale.ROOT);
			List<String> tables = DatabaseTables.grows(name) ? List.of(name)
					: List.copyOf(aliases.getOrDefault(name, Set.of()));
			if (tables.stream().anyMatch(DatabaseTables::grows)) {
				scans.add(new Scan(line, name, tables));
			}
		}
		return scans;
	}

	private static List<String> run(Connection real, String sql, List<@Nullable Object> parameters)
			throws SQLException {
		try (PreparedStatement statement = real.prepareStatement("EXPLAIN QUERY PLAN " + sql)) {
			for (int i = 0; i < parameters.size(); i++) {
				statement.setObject(i + 1, parameters.get(i));
			}
			List<String> lines = new ArrayList<>();
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					lines.add(rows.getString("detail"));
				}
			}
			return lines;
		}
	}

}
