package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Leituras de texto comuns aos tradutores de recibo: "R$ 1.234,56" vira dinheiro, "Rótulo: valor" vira valor. */
final class ReceiptText {

	static final String MONEY = "R\\$\\s*(\\d{1,3}(?:\\.\\d{3})*|\\d+),(\\d{2})";

	private ReceiptText() {
	}

	/** O texto sem espaços duplicados nem espaços não separáveis. */
	static String clean(String text) {
		return text.replace(' ', ' ').replaceAll("\\s+", " ").strip();
	}

	/** O primeiro valor em reais que vem logo depois de {@code label} no texto. */
	static Optional<BigDecimal> moneyAfter(String text, String label) {
		Matcher matcher = Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(label) + "\\s*:?\\s*" + MONEY).matcher(text);
		if (!matcher.find()) {
			return Optional.empty();
		}
		return Optional.of(money(matcher.group(1), matcher.group(2)));
	}

	static BigDecimal money(String integer, String cents) {
		return new BigDecimal(integer.replace(".", "") + "." + cents);
	}

	/** O texto que vem depois de {@code label} até o fim do token (sem espaços), ou vazio. */
	static Optional<String> tokenAfter(String text, String label) {
		Matcher matcher = Pattern.compile(Pattern.quote(label) + "\\s*:?\\s*([\\w.\\-]+)").matcher(text);
		return matcher.find() ? Optional.of(matcher.group(1).replaceAll("[.\\-]+$", "")) : Optional.empty();
	}
}
