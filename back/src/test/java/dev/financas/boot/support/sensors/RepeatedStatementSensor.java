package dev.financas.boot.support.sensors;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * O sensor de comando repetido (ADR-0052, item 1; o {@code repeatedStatements} do jOOQ, sem exigir a sequência): a
 * mesma leitura ({@code SELECT} ou {@code WITH}, pelo SQL normalizado) mais de uma vez numa {@link WorkUnit}. Com os
 * mesmos parâmetros em todas as vezes, é a releitura; com parâmetros diferentes, o N+1.
 * <p>
 * Uma gravação recomeça a contagem das leituras que tocam a tabela gravada (emenda da #565 ao ADR-0052, a mesma regra
 * do ADR-0053: o que a transação leu vale até uma gravação do tipo): a releitura do "depois" do histórico (ADR-0016)
 * não repete a leitura do "antes". Só a mesma leitura entre duas gravações da tabela dela é achado.
 * <p>
 * Entre duas gravações, a releitura (os mesmos parâmetros) conta venha de onde vier; o N+1 (parâmetros diferentes) só
 * conta entre execuções que saem do mesmo ponto do código do Cofre, com a mesma pilha, como as voltas de um laço
 * (emenda da #565, etapa 7): o caso de uso e o classificador lendo cada um a sua chave do mesmo tipo não são N+1.
 */
public final class RepeatedStatementSensor {

	/** O nome do sensor, a seção do relatório. */
	public static final String NAME = "Comando repetido";

	static final String REREAD_FIX = "leia uma vez e passe adiante";

	static final String N_PLUS_ONE_FIX = "uma consulta só, com `IN` ou junção";

	private RepeatedStatementSensor() {
	}

	/** Os achados da unidade: um por leitura repetida entre duas gravações das tabelas dela. */
	public static List<Finding> findings(WorkUnit unit) {
		Map<String, Reads> bySql = new LinkedHashMap<>();
		for (WorkUnit.Execution execution : unit.executions()) {
			String sql = execution.sql();
			if (Sql.isRead(sql)) {
				bySql.computeIfAbsent(execution.normalizedSql(), normalized -> new Reads(Sql.readTables(sql)))
					.read(execution);
			}
			else {
				Sql.writtenTable(sql).ifPresent(table -> bySql.values().forEach(reads -> reads.wrote(table)));
			}
		}
		List<Finding> findings = new ArrayList<>();
		bySql.forEach((sql, reads) -> {
			List<WorkUnit.Execution> executions = reads.repeated();
			if (!executions.isEmpty()) {
				boolean sameParameters = !reads.nPlusOne();
				WorkUnit.Execution repeated = executions.get(1);
				findings.add(new Finding(NAME, unit.name() + ", " + repeated.site(),
						(sameParameters ? "releitura" : "N+1") + ": `" + sql + "` " + executions.size() + " vezes",
						sameParameters ? REREAD_FIX : N_PLUS_ONE_FIX));
			}
		});
		return findings;
	}

	/**
	 * As execuções de uma leitura, em trechos: cada gravação de uma das tabelas dela fecha o trecho aberto. O que se
	 * repete é o que caiu num trecho com mais de uma execução.
	 */
	private static final class Reads {

		private final Set<String> tables;

		private final List<WorkUnit.Execution> repeated = new ArrayList<>();

		private List<WorkUnit.Execution> segment = new ArrayList<>();

		private boolean nPlusOne;

		Reads(Set<String> tables) {
			this.tables = tables;
		}

		void read(WorkUnit.Execution execution) {
			segment.add(execution);
		}

		void wrote(String table) {
			if (tables.contains(table)) {
				close();
			}
		}

		List<WorkUnit.Execution> repeated() {
			close();
			return repeated;
		}

		/** Algum trecho teve um N+1: o N+1 é por trecho e por ponto do código, não entre trechos. */
		boolean nPlusOne() {
			return nPlusOne;
		}

		/**
		 * Fecha o trecho: repetem as execuções com os mesmos parâmetros de outra (a releitura) e as do mesmo ponto do
		 * código com parâmetros diferentes entre si (o N+1), na ordem em que rodaram.
		 */
		private void close() {
			Set<Integer> found = new TreeSet<>();
			groups(WorkUnit.Execution::parameters).forEach(group -> {
				if (group.size() > 1) {
					found.addAll(group);
				}
			});
			groups(WorkUnit.Execution::stack).forEach(group -> {
				if (group.stream().map(i -> segment.get(i).parameters()).distinct().count() > 1) {
					found.addAll(group);
					nPlusOne = true;
				}
			});
			found.forEach(i -> repeated.add(segment.get(i)));
			segment = new ArrayList<>();
		}

		/** As posições das execuções do trecho, agrupadas pela chave. */
		private Collection<List<Integer>> groups(Function<WorkUnit.Execution, ?> key) {
			Map<Object, List<Integer>> groups = new LinkedHashMap<>();
			for (int i = 0; i < segment.size(); i++) {
				groups.computeIfAbsent(key.apply(segment.get(i)), k -> new ArrayList<>()).add(i);
			}
			return groups.values();
		}

	}

}
