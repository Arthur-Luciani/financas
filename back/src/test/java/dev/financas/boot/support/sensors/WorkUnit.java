package dev.financas.boot.support.sensors;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.jspecify.annotations.Nullable;

/**
 * Uma unidade de trabalho observada pelos sensores do banco (ADR-0052, item 2): uma requisição HTTP ou uma execução
 * em segundo plano. A unidade fica presa à thread que a abriu; o {@link JdbcObserver} registra nela cada comando
 * executado e cada linha lida. O que roda sem unidade aberta na thread (o Flyway, a semente, as conferências do
 * {@code FlowTest}) não é registrado.
 */
public final class WorkUnit implements AutoCloseable {

	/**
	 * Um comando executado: o SQL como o driver o recebeu, os parâmetros, onde, no código do Cofre, ele saiu (o site) e
	 * a pilha do código do Cofre até ali, de dentro para fora (classe, método e linha de cada quadro). Duas execuções
	 * com a mesma pilha saíram do mesmo ponto do código, como as voltas de um laço.
	 */
	public record Execution(String sql, List<@Nullable Object> parameters, String site, List<String> stack) {

		public Execution {
			Objects.requireNonNull(sql, "sql");
			parameters = Collections.unmodifiableList(new ArrayList<>(parameters));
			Objects.requireNonNull(site, "site");
			stack = List.copyOf(stack);
		}

		/** O SQL normalizado, para comparar dois comandos ({@link Sql#normalize}). */
		public String normalizedSql() {
			return Sql.normalize(sql);
		}

	}

	private static final ThreadLocal<@Nullable WorkUnit> CURRENT = new ThreadLocal<>();

	private static final Queue<WorkUnit> FINISHED = new ConcurrentLinkedQueue<>();

	private String name;

	private final List<Execution> executions = new ArrayList<>();

	private long rowsRead;

	private WorkUnit(String name) {
		this.name = name;
	}

	/** Abre uma unidade na thread atual. Recusa abrir uma dentro de outra. */
	public static WorkUnit open(String name) {
		WorkUnit open = CURRENT.get();
		if (open != null) {
			throw new IllegalStateException("já há uma unidade aberta nesta thread: " + open.name);
		}
		WorkUnit unit = new WorkUnit(name);
		CURRENT.set(unit);
		return unit;
	}

	/** A unidade aberta na thread atual, se houver. */
	static @Nullable WorkUnit current() {
		return CURRENT.get();
	}

	/** Fecha a unidade: a thread deixa de ser observada. */
	@Override
	public void close() {
		if (CURRENT.get() == this) {
			CURRENT.remove();
		}
	}

	/** O nome definitivo, quando só se sabe no fim (o padrão da rota, depois da cadeia de filtros). */
	public void rename(String newName) {
		this.name = newName;
	}

	public String name() {
		return name;
	}

	/** Os comandos executados na unidade, em ordem. */
	public synchronized List<Execution> executions() {
		return List.copyOf(executions);
	}

	/** Quantas linhas os comandos da unidade leram ({@code ResultSet.next()} que devolveu {@code true}). */
	public synchronized long rowsRead() {
		return rowsRead;
	}

	synchronized void executed(Execution execution) {
		executions.add(execution);
	}

	synchronized void rowRead() {
		rowsRead++;
	}

	/**
	 * A unidade terminou e vai para os sensores: o {@code FlowTest} as recolhe depois de cada teste
	 * ({@link #drainFinished()}). Quem a abriu (o filtro, o decorador do executor) é quem a entrega.
	 */
	public static void finished(WorkUnit unit) {
		FINISHED.add(unit);
	}

	/** As unidades terminadas desde a última chamada. */
	public static List<WorkUnit> drainFinished() {
		List<WorkUnit> drained = new ArrayList<>();
		for (WorkUnit unit = FINISHED.poll(); unit != null; unit = FINISHED.poll()) {
			drained.add(unit);
		}
		return drained;
	}

}
