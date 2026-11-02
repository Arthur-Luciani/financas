package dev.financas.classification.domain.order;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * O valor do gasto aparece no texto do email? (ADR-0044, item 1).
 *
 * Heurística: o valor citado no texto (docs/heuristicas.md). Vale a grafia brasileira, "42,90" e, de mil para cima,
 * "1.169,99" ou "1169,99", com "R$" ou sem; o número não pode ter dígito, ponto ou vírgula colado antes nem dígito
 * depois, para "142,90" e "42,901" não citarem "42,90".
 */
public final class AmountInText {

	private AmountInText() {
	}

	/** O texto cita {@code value} (positivo, com duas casas)? */
	public static boolean cites(String text, BigDecimal value) {
		DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
		symbols.setDecimalSeparator(',');
		symbols.setGroupingSeparator('.');
		String plain = new DecimalFormat("0.00", symbols).format(value.abs());
		String grouped = new DecimalFormat("#,##0.00", symbols).format(value.abs());
		for (String spelling : new String[] { plain, grouped }) {
			if (Pattern.compile("(?<![\\d.,])" + Pattern.quote(spelling) + "(?!\\d)").matcher(text).find()) {
				return true;
			}
		}
		return false;
	}
}
