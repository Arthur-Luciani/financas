package dev.financas.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Uma anotacao rapida do mes, como o usuario escreve no bloco de notas: valor e o que foi,
 * com a data opcional na frente.
 *
 * <pre>
 * 390 aula de bateria
 * 576,84 pedal e baqueta
 * R$ 55 - racha pizza
 * 18/08 1.234,50 conserto do carro
 * </pre>
 *
 * @param amount valor (sempre positivo; casa com saidas e entradas)
 * @param date   dia informado; nulo se a linha nao tem data
 * @param text   o que foi
 * @param line   a linha original, para mostrar ao usuario
 */
public record QuickNote(BigDecimal amount, LocalDate date, String text, String line) {

	public static final int MAX_TEXT_LENGTH = 120;

	private static final Pattern LINE = Pattern.compile(
			"^(?:(\\d{1,2})/(\\d{1,2})\\s+)?(?:R\\$\\s*)?(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)\\s*[-–:]?\\s*(\\S.*)$",
			Pattern.CASE_INSENSITIVE);

	public QuickNote {
		Objects.requireNonNull(amount, "amount must not be null");
		Objects.requireNonNull(text, "text must not be null");
	}

	/** Resultado da leitura do bloco colado: as anotacoes e as linhas que nao deu para entender. */
	public record Parsed(List<QuickNote> notes, List<String> invalidLines) {
	}

	/**
	 * Le o bloco colado, uma anotacao por linha (linhas vazias sao ignoradas). As datas
	 * "dd/mm" sao do mes {@code period}.
	 */
	public static Parsed parseAll(String block, YearMonth period) {
		List<QuickNote> notes = new ArrayList<>();
		List<String> invalid = new ArrayList<>();
		for (String raw : block == null ? new String[0] : block.split("\\R")) {
			String line = raw.strip();
			if (line.isEmpty()) {
				continue;
			}
			Matcher m = LINE.matcher(line);
			LocalDate date = null;
			if (m.matches() && m.group(1) != null) {
				date = dateIn(period, m.group(1), m.group(2));
			}
			BigDecimal amount = m.matches() ? parseAmount(m.group(3)) : null;
			if (!m.matches() || amount == null || amount.signum() == 0 || (m.group(1) != null && date == null)) {
				invalid.add(line);
				continue;
			}
			String text = m.group(4).strip();
			if (text.length() > MAX_TEXT_LENGTH) {
				text = text.substring(0, MAX_TEXT_LENGTH);
			}
			notes.add(new QuickNote(amount, date, text, line));
		}
		return new Parsed(notes, invalid);
	}

	/**
	 * "576,84" / "1.234,50" (padrao brasileiro), "390", e tambem "390.5" (ponto decimal
	 * quando ha 1-2 casas depois dele).
	 */
	static BigDecimal parseAmount(String value) {
		String normalized;
		if (value.contains(",")) {
			normalized = value.replace(".", "").replace(',', '.');
		}
		else if (value.matches("\\d+\\.\\d{1,2}")) {
			normalized = value;
		}
		else {
			normalized = value.replace(".", "");
		}
		try {
			return new BigDecimal(normalized);
		}
		catch (NumberFormatException e) {
			return null;
		}
	}

	private static LocalDate dateIn(YearMonth period, String day, String month) {
		int m = Integer.parseInt(month);
		int d = Integer.parseInt(day);
		if (m != period.getMonthValue() || d < 1 || d > period.lengthOfMonth()) {
			return null;
		}
		return period.atDay(d);
	}
}
