package dev.financas.domain.rule;

import java.util.Objects;

import dev.financas.domain.transaction.Counterparty;

/**
 * Uma condicao de texto de uma regra (ADR-0012): "e", "contem" ou "comeca com" um texto,
 * comparado pela forma normalizada ({@link Counterparty#key}: maiusculas, sem acento, sem
 * pontuacao). Assim "Norden" casa com "NordenBlumenau" e "ted conta salario" com
 * "TED CONTA SALARIO".
 *
 * @param text o texto ja normalizado
 */
public record TextMatch(Op op, String text) {

	/** "contem" com menos que isto pegaria quase tudo. */
	public static final int MIN_PARTIAL_LENGTH = 3;

	public enum Op {
		IS, CONTAINS, STARTS_WITH
	}

	public TextMatch {
		Objects.requireNonNull(op, "op must not be null");
		text = Counterparty.key(text);
		if (text == null) {
			throw new IllegalArgumentException("Falta o texto da condição");
		}
		if (op != Op.IS && text.length() < MIN_PARTIAL_LENGTH) {
			throw new IllegalArgumentException(
					"Texto curto demais para \"contém\": use pelo menos " + MIN_PARTIAL_LENGTH + " letras");
		}
	}

	/** A condicao, ou nula se nao ha texto (condicao ausente). */
	public static TextMatch of(Op op, String text) {
		return op == null || text == null || text.isBlank() ? null : new TextMatch(op, text);
	}

	public boolean matches(String value) {
		String key = Counterparty.key(value);
		if (key == null) {
			return false;
		}
		return switch (op) {
			case IS -> key.equals(text);
			case CONTAINS -> key.contains(text);
			case STARTS_WITH -> key.startsWith(text);
		};
	}
}
