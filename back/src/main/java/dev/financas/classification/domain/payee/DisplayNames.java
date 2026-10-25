package dev.financas.classification.domain.payee;

import java.util.Locale;
import java.util.Set;

/**
 * Como o Cofre escreve um nome que o banco manda todo em maiúsculas ("PADARIA DO ZE" → "Padaria do
 * Ze"): a primeira letra de cada palavra em maiúscula, conectivos em minúscula (salvo na primeira
 * palavra), siglas curtas sem vogal e sufixos societários como são. Um nome que já tem alguma
 * minúscula ("iFood") fica como veio. Só a escrita muda: a chave de comparação é a
 * {@link CounterpartyNames#key}, que não depende da caixa.
 *
 * <p>
 * Heurística: nome em maiúsculas vira caixa de título (docs/heuristicas.md).
 */
public final class DisplayNames {

	private static final Locale PT_BR = Locale.of("pt", "BR");

	private static final Set<String> CONNECTIVES = Set.of("de", "da", "do", "das", "dos", "e");

	/** Siglas que têm vogal mas ficam em maiúsculas: sufixos societários e documentos. */
	private static final Set<String> ACRONYMS = Set.of("ME", "MEI", "EPP", "SA", "CPF", "CNPJ");

	/** As siglas sem vogal têm até este tamanho (XP, BB, BTG). */
	private static final int MAX_ACRONYM_LENGTH = 3;

	private DisplayNames() {
	}

	/** O nome para mostrar; o mesmo se não vem todo em maiúsculas (ou se é nulo ou vazio). */
	public static String of(String name) {
		if (!isAllUppercase(name)) {
			return name;
		}
		StringBuilder out = new StringBuilder();
		for (String word : name.strip().split("\\s+", -1)) {
			if (!out.isEmpty()) {
				out.append(' ');
			}
			out.append(format(word, out.isEmpty()));
		}
		return out.toString();
	}

	/** O nome mudaria ao ser formatado? */
	public static boolean changes(String name) {
		return name != null && !of(name).equals(name);
	}

	private static boolean isAllUppercase(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		boolean letter = false;
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (Character.isLowerCase(c)) {
				return false;
			}
			letter |= Character.isLetter(c);
		}
		return letter;
	}

	private static String format(String word, boolean first) {
		String lower = word.toLowerCase(PT_BR);
		if (!first && CONNECTIVES.contains(lower)) {
			return lower;
		}
		if (hasDigit(word) && word.chars().anyMatch(Character::isLetter)) {
			return word;
		}
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < word.length()) {
			if (!Character.isLetter(word.charAt(i))) {
				out.append(word.charAt(i++));
				continue;
			}
			int end = i;
			while (end < word.length() && Character.isLetter(word.charAt(end))) {
				end++;
			}
			out.append(segment(word.substring(i, end)));
			i = end;
		}
		return out.toString();
	}

	private static String segment(String letters) {
		if (ACRONYMS.contains(letters) || (letters.length() <= MAX_ACRONYM_LENGTH && !hasVowel(letters))) {
			return letters;
		}
		return letters.substring(0, 1) + letters.substring(1).toLowerCase(PT_BR);
	}

	private static boolean hasVowel(String letters) {
		return letters.toLowerCase(PT_BR).chars().anyMatch(c -> "aeiouyáàâãéêíóôõúü".indexOf(c) >= 0);
	}

	private static boolean hasDigit(String word) {
		return word.chars().anyMatch(Character::isDigit);
	}
}
