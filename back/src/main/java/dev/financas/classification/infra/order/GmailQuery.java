package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * A busca {@code X-GM-RAW} do Gmail por um valor numa janela de datas (ADR-0042, item 3): o valor com vírgula
 * ({@code "52,74"}) e, de mil para cima, também com o ponto ({@code "1.169,99" OR "1169,99"}), que é a grafia que o
 * email traz. {@code after:} é inclusivo e {@code before:} exclusivo, então o fim entra um dia depois.
 */
final class GmailQuery {

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy/MM/dd");

	private GmailQuery() {
	}

	static String of(BigDecimal value, LocalDate from, LocalDate to) {
		String plain = value.setScale(2).toPlainString().replace('.', ',');
		String amount;
		if (value.abs().compareTo(new BigDecimal("1000")) >= 0) {
			String integer = plain.substring(0, plain.indexOf(','));
			String cents = plain.substring(plain.indexOf(','));
			String grouped = group(integer);
			amount = "(\"" + grouped + cents + "\" OR \"" + plain + "\")";
		}
		else {
			amount = "\"" + plain + "\"";
		}
		return amount + " after:" + DAY.format(from) + " before:" + DAY.format(to.plusDays(1));
	}

	private static String group(String integer) {
		StringBuilder out = new StringBuilder();
		int first = integer.length() % 3;
		if (first > 0) {
			out.append(integer, 0, first);
		}
		for (int i = first; i < integer.length(); i += 3) {
			if (out.length() > 0) {
				out.append('.');
			}
			out.append(integer, i, i + 3);
		}
		return out.toString();
	}
}
