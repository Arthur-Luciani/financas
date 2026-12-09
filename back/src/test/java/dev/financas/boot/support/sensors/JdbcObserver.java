package dev.financas.boot.support.sensors;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.sql.DataSource;

import org.jspecify.annotations.Nullable;

/**
 * O observador JDBC dos sensores do banco (ADR-0052, item 2): proxies do JDK sobre o {@link DataSource}, a
 * {@link Connection}, o {@link Statement}/{@link PreparedStatement} e o {@link ResultSet}. Cada execução feita numa
 * thread com uma {@link WorkUnit} aberta vai para ela, com o SQL, os parâmetros ({@code set*}) e as linhas do código
 * do Cofre na pilha (a primeira é o site); cada {@code ResultSet.next()} que devolve {@code true} conta uma linha lida. Sem unidade
 * aberta, nada é registrado. Antes de o comando rodar, o {@link QueryPlanSensor} pega o plano dele na conexão de
 * verdade. O comportamento do JDBC não muda: toda chamada vai para o objeto de verdade.
 */
public final class JdbcObserver {

	/** Os pacotes que não contam como "onde": o próprio suporte de teste. */
	private static final String SUPPORT = "dev.financas.boot.support.";

	private static final StackWalker WALKER = StackWalker.getInstance();

	private JdbcObserver() {
	}

	/** O {@code DataSource} observado, com o sensor do plano da execução. */
	public static DataSource wrap(DataSource target) {
		return wrap(target, QueryPlanSensor.instance());
	}

	/** O {@code DataSource} observado, com este sensor do plano (o autoteste, com um banco próprio). */
	public static DataSource wrap(DataSource target, QueryPlanSensor plans) {
		return proxy(DataSource.class, target, (proxy, method, args) -> {
			Object result = call(target, method, args);
			return result instanceof Connection connection ? connection(connection, plans) : result;
		});
	}

	private static Connection connection(Connection target, QueryPlanSensor plans) {
		return proxy(Connection.class, target, new InvocationHandler() {
			@Override
			public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args)
					throws Throwable {
				Object result = call(target, method, args);
				if (result instanceof PreparedStatement statement && method.getName().equals("prepareStatement")
						&& args != null && args[0] instanceof String sql) {
					return preparedStatement(statement, sql, new Observed((Connection) proxy, target, plans));
				}
				if (result instanceof Statement statement && method.getName().equals("createStatement")) {
					return statement(statement, new Observed((Connection) proxy, target, plans));
				}
				return result;
			}
		});
	}

	/** A conexão de um comando: o proxy, que o comando devolve, e a de verdade, onde o plano roda. */
	private record Observed(Connection proxy, Connection real, QueryPlanSensor plans) {
	}

	private static Statement statement(Statement target, Observed connection) {
		return proxy(Statement.class, target, (proxy, method, args) -> {
			if (method.getName().startsWith("execute") && args != null && args.length > 0
					&& args[0] instanceof String sql) {
				executed(sql, List.of(), connection);
			}
			return result(target, method, args, connection.proxy());
		});
	}

	private static PreparedStatement preparedStatement(PreparedStatement target, String sql, Observed connection) {
		Map<Integer, @Nullable Object> parameters = new TreeMap<>();
		return proxy(PreparedStatement.class, target, (proxy, method, args) -> {
			String name = method.getName();
			if (name.startsWith("set") && args != null && args.length >= 2 && args[0] instanceof Integer index) {
				// o setNull(índice, tipo) leva o tipo SQL no segundo argumento, não o valor
				parameters.put(index, name.equals("setNull") ? null : comparable(args[1]));
			}
			else if (name.equals("clearParameters")) {
				parameters.clear();
			}
			else if (name.startsWith("execute") && (args == null || args.length == 0)) {
				executed(sql, new ArrayList<>(parameters.values()), connection);
			}
			else if (name.startsWith("execute") && args != null && args.length > 0 && args[0] instanceof String other) {
				executed(other, List.of(), connection);
			}
			return result(target, method, args, connection.proxy());
		});
	}

	private static @Nullable Object result(Statement target, Method method, @Nullable Object @Nullable [] args,
			Connection connection) throws Throwable {
		Object result = call(target, method, args);
		String name = method.getName();
		if (result instanceof ResultSet resultSet && (name.equals("executeQuery") || name.equals("getResultSet"))) {
			return resultSet(resultSet);
		}
		if (name.equals("getConnection")) {
			return connection;
		}
		return result;
	}

	private static ResultSet resultSet(ResultSet target) {
		return proxy(ResultSet.class, target, (proxy, method, args) -> {
			Object result = call(target, method, args);
			if (method.getName().equals("next") && Boolean.TRUE.equals(result)) {
				WorkUnit unit = WorkUnit.current();
				if (unit != null) {
					unit.rowRead();
				}
			}
			return result;
		});
	}

	private static void executed(String sql, List<@Nullable Object> parameters, Observed connection) {
		WorkUnit unit = WorkUnit.current();
		if (unit != null) {
			connection.plans().explain(connection.real(), sql, parameters);
			List<String> stack = stack();
			unit.executed(new WorkUnit.Execution(sql, parameters,
					stack.isEmpty() ? "fora do código do Cofre" : stack.getFirst(), stack));
		}
	}

	/**
	 * As linhas do código do Cofre na pilha, fora do suporte de teste, de dentro para fora: a primeira é o site do
	 * comando, e a lista inteira diz de que ponto do código ele saiu.
	 */
	private static List<String> stack() {
		return WALKER.walk(frames -> frames
			.filter(f -> f.getClassName().startsWith("dev.financas.") && !f.getClassName().startsWith(SUPPORT))
			.map(f -> f.getClassName() + "." + f.getMethodName() + " (" + f.getFileName() + ":" + f.getLineNumber()
					+ ")")
			.toList());
	}

	/** O valor do parâmetro numa forma que se compara por valor (o {@code byte[]} vira texto). */
	private static @Nullable Object comparable(@Nullable Object value) {
		if (value instanceof byte[] bytes) {
			return Arrays.toString(bytes);
		}
		if (value instanceof Object[] array) {
			return Arrays.deepToString(array);
		}
		return value;
	}

	private static @Nullable Object call(Object target, Method method, @Nullable Object @Nullable [] args)
			throws Throwable {
		try {
			return method.invoke(target, args);
		}
		catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}

	@SuppressWarnings("ReferenceEquality")
	private static boolean sameObject(Object a, @Nullable Object b) {
		return a == b;
	}

	private static <T> T proxy(Class<T> type, T target, InvocationHandler handler) {
		InvocationHandler identity = (proxy, method, args) -> switch (method.getName()) {
			// o proxy é igual só a si mesmo, como os objetos do driver
			case "equals" -> method.getParameterCount() == 1 && args != null ? sameObject(proxy, args[0])
					: handler.invoke(proxy, method, args);
			case "hashCode" -> method.getParameterCount() == 0 ? System.identityHashCode(proxy)
					: handler.invoke(proxy, method, args);
			case "toString" -> method.getParameterCount() == 0 ? "observado(" + target + ")"
					: handler.invoke(proxy, method, args);
			default -> handler.invoke(proxy, method, args);
		};
		return type.cast(Proxy.newProxyInstance(JdbcObserver.class.getClassLoader(), new Class<?>[] { type }, identity));
	}

}
