package dev.financas.classification.domain.rule;

import java.util.Objects;

import dev.financas.classification.domain.payee.CounterpartyNames;

/**
 * Uma condição de texto de uma regra (ADR-0012): "é", "contém" ou "começa com", comparando pela
 * chave normalizada ({@link CounterpartyNames#key}). Assim "Norden" casa com "NordenBlumenau" e
 * "ted conta salário" com "TED CONTA SALARIO".
 *
 * @param text já normalizado
 */
public record TextMatch(Op op, String text) {

	/** "Contém" com menos que isto pegaria quase tudo. */
	public static final int MIN_PARTIAL_LENGTH = 3;

	/** Gravado no banco pelo nome. */
	public enum Op {
		IS, CONTAINS, STARTS_WITH
	}

	public TextMatch {
		Objects.requireNonNull(op, "op must not be null");
		text = CounterpartyNames.key(text);
		if (text == null) {
			throw new IllegalArgumentException("Falta o texto da condição");
		}
		if (op != Op.IS && text.length() < MIN_PARTIAL_LENGTH) {
			throw new IllegalArgumentException(
					"Texto curto demais para \"contém\": use pelo menos " + MIN_PARTIAL_LENGTH + " letras");
		}
	}

	/** A condição, ou nula se não há operador ou texto (condição ausente). */
	public static TextMatch of(Op op, String text) {
		return op == null || text == null || text.isBlank() ? null : new TextMatch(op, text);
	}

	public boolean matches(String value) {
		String key = CounterpartyNames.key(value);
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
