package dev.financas.boot.support.sensors;

import java.util.Locale;
import java.util.regex.Pattern;

/** O texto do SQL para os sensores do banco: a forma normalizada de comparar e o tipo do comando. */
public final class Sql {

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|--[^\\n]*");

	private static final Pattern WRITE = Pattern.compile("(?i)\\b(INSERT|UPDATE|DELETE|REPLACE)\\b");

	private static final Pattern SELECT = Pattern.compile("(?i)\\bSELECT\\b");

	private static final Pattern IN_LIST = Pattern.compile("(?i)\\bIN\\s*\\(\\s*\\?(\\s*,\\s*\\?)*\\s*\\)");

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

}
