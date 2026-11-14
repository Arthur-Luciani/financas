package dev.financas.boot.support.sensors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * O sensor de comando repetido (ADR-0052, item 1; o {@code repeatedStatements} do jOOQ, sem exigir a sequência): a
 * mesma leitura ({@code SELECT} ou {@code WITH}, pelo SQL normalizado) mais de uma vez numa {@link WorkUnit}. Com os
 * mesmos parâmetros em todas as vezes, é a releitura; com parâmetros diferentes, o N+1.
 */
public final class RepeatedStatementSensor {

	/** O nome do sensor, a seção do relatório. */
	public static final String NAME = "Comando repetido";

	static final String REREAD_FIX = "leia uma vez e passe adiante";

	static final String N_PLUS_ONE_FIX = "uma consulta só, com `IN` ou junção";

	private RepeatedStatementSensor() {
	}

	/** Os achados da unidade: um por leitura repetida. */
	public static List<Finding> findings(WorkUnit unit) {
		Map<String, List<WorkUnit.Execution>> bySql = new LinkedHashMap<>();
		for (WorkUnit.Execution execution : unit.executions()) {
			if (Sql.isRead(execution.sql())) {
				bySql.computeIfAbsent(execution.normalizedSql(), sql -> new ArrayList<>()).add(execution);
			}
		}
		List<Finding> findings = new ArrayList<>();
		bySql.forEach((sql, executions) -> {
			if (executions.size() > 1) {
				boolean sameParameters = executions.stream().map(WorkUnit.Execution::parameters).distinct().count() == 1;
				WorkUnit.Execution repeated = executions.get(1);
				findings.add(new Finding(NAME, unit.name() + ", " + repeated.site(),
						(sameParameters ? "releitura" : "N+1") + ": `" + sql + "` " + executions.size() + " vezes",
						sameParameters ? REREAD_FIX : N_PLUS_ONE_FIX));
			}
		});
		return findings;
	}

}
