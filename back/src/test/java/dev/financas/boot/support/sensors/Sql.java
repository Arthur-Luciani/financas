package dev.financas.boot.support.sensors;

import java.util.Locale;
import java.util.regex.Pattern;

/** O texto do SQL para os sensores do banco: a forma normalizada de comparar e o tipo do comando. */
public final class Sql {

	private static final Pattern SPACES = Pattern.compile("\\s+");

	private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|--[^\\n]*");

	private static final Pattern WRITE = Pattern.compile("(?i)\\b(INSERT|UPDATE|DELETE|REPLACE)\\b");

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
		String head = normalize(COMMENTS.matcher(sql).replaceAll(" "));
		while (head.startsWith("(")) {
			head = head.substring(1).strip();
		}
		String upper = head.toUpperCase(Locale.ROOT);
		return upper.startsWith("SELECT") || (upper.startsWith("WITH") && !WRITE.matcher(upper).find());
	}

}
