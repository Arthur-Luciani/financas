package dev.financas.boot.support.sensors;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** O texto do SQL para os sensores do banco: a forma normalizada de comparar e o tipo do comando. */
public final class Sql {

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|--[^\\n]*");

	private static final Pattern WRITE = Pattern.compile("(?i)\\b(INSERT|UPDATE|DELETE|REPLACE)\\b");

	private static final Pattern SELECT = Pattern.compile("(?i)\\bSELECT\\b");

	private static final Pattern IN_LIST = Pattern.compile("(?i)\\bIN\\s*\\(\\s*\\?(\\s*,\\s*\\?)*\\s*\\)");

	private static final Pattern WRITTEN_TABLE = Pattern.compile(
			"(?i)^(?:WITH\\b.*?\\)\\s*)?(?:INSERT|REPLACE)(?:\\s+OR\\s+\\w+)?\\s+INTO\\s+\"?(\\w+)|^(?:WITH\\b.*?\\)\\s*)?UPDATE(?:\\s+OR\\s+\\w+)?\\s+\"?(\\w+)|^(?:WITH\\b.*?\\)\\s*)?DELETE\\s+FROM\\s+\"?(\\w+)");

	private static final Pattern READ_TABLE = Pattern.compile("(?i)\\b(?:FROM|JOIN)\\s+\"?(\\w+)");

	private Sql() {
	}

	/**
	 * Espaços colapsados e a lista {@code IN (?, ?, …)} reduzida a {@code IN (?…)}: o mesmo comando com listas de
	 * tamanhos diferentes é o mesmo comando.
	 */
	public static String normalize(String sql) {
		String collapsed = SPACES.matcher(sql.strip()).replaceAll(" ");
		return IN_LIST.matcher(collapsed).replaceAll("IN (?…)");
	}

	/**
	 * O comando só lê: começa por {@code SELECT}, ou por {@code WITH} sem gravar ({@code WITH … UPDATE} é gravação).
	 * Os comentários do começo não contam.
	 */
	public static boolean isRead(String sql) {
		String upper = head(sql);
		return upper.startsWith("SELECT") || (upper.startsWith("WITH") && !WRITE.matcher(upper).find());
	}

	/**
	 * O comando lê alguma tabela e tem um plano que vale olhar: {@code SELECT}, {@code WITH} (mesmo o que grava),
	 * {@code UPDATE}, {@code DELETE} e {@code INSERT … SELECT}. O {@code INSERT … VALUES} não lê.
	 */
	public static boolean isPlanned(String sql) {
		String upper = head(sql);
		return upper.startsWith("SELECT") || upper.startsWith("WITH") || upper.startsWith("UPDATE")
				|| upper.startsWith("DELETE")
				|| ((upper.startsWith("INSERT") || upper.startsWith("REPLACE")) && SELECT.matcher(upper).find());
	}

	/** O começo do comando em maiúsculas, sem comentários nem parênteses de abertura. */
	private static String head(String sql) {
		String head = normalize(COMMENTS.matcher(sql).replaceAll(" "));
		while (head.startsWith("(")) {
			head = head.substring(1).strip();
		}
		return head.toUpperCase(Locale.ROOT);
	}

	/**
	 * A tabela que o comando grava ({@code INSERT}, {@code REPLACE}, {@code UPDATE} ou {@code DELETE}, inclusive depois
	 * de um {@code WITH}), em minúsculas; vazio se ele não grava.
	 */
	public static Optional<String> writtenTable(String sql) {
		if (isRead(sql)) {
			return Optional.empty();
		}
		Matcher matcher = WRITTEN_TABLE.matcher(normalize(COMMENTS.matcher(sql).replaceAll(" ")));
		if (!matcher.find()) {
			return Optional.empty();
		}
		for (int group = 1; group <= matcher.groupCount(); group++) {
			if (matcher.group(group) != null) {
				return Optional.of(matcher.group(group).toLowerCase(Locale.ROOT));
			}
		}
		return Optional.empty();
	}

	/**
	 * As tabelas que o comando lê (os nomes depois de {@code FROM} e de {@code JOIN}, também nas subconsultas), em
	 * minúsculas. Um nome de {@code WITH} entra como se fosse tabela, o que só faz o conjunto maior.
	 */
	public static Set<String> readTables(String sql) {
		Set<String> tables = new LinkedHashSet<>();
		Matcher matcher = READ_TABLE.matcher(COMMENTS.matcher(sql).replaceAll(" "));
		while (matcher.find()) {
			tables.add(matcher.group(1).toLowerCase(Locale.ROOT));
		}
		return tables;
	}

}
