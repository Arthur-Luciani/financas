package dev.financas.classification.domain.payee;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.financas.ledger.domain.transaction.PersonType;

/**
 * O nome da contraparte: a chave normalizada com que regras e favorecidos comparam nomes (ADR-0002, ADR-0008).
 *
 * <p>
 * Heurística: O nome cortado pelo banco (`truncationOf`) “provavelmente é o mesmo” (docs/heuristicas.md).
 */
public final class CounterpartyNames {

	private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

	private static final Pattern NOT_ALNUM = Pattern.compile("[^A-Z0-9]+");

	/**
	 * O Pix via Open Finance corta o nome em 25 caracteres: um nome que é começo de outro, com pelo
	 * menos este tamanho, provavelmente é o mesmo.
	 */
	public static final int MIN_TRUNCATION = 20;

	private CounterpartyNames() {
	}

	/**
	 * A chave: maiúsculas, sem acento, com espaços e pontuação colapsados. "Beltrano  Augusto" e
	 * "BELTRANO AUGUSTO" viram a mesma; "ZP* MARVERDE" e "ZP. MARVERDE" também. Nula se não sobra
	 * nada.
	 */
	public static String key(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		String noAccents = DIACRITICS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
		String key = NOT_ALNUM.matcher(noAccents.toUpperCase(Locale.ROOT)).replaceAll(" ").strip();
		return key.isEmpty() ? null : key;
	}

	/**
	 * A contraparte é uma pessoa? Só o tipo que a fonte informa decide; sem ele ela é desconhecida e conta como
	 * pessoa, o lado conservador (a sugestão de regra pede o mesmo valor, e o nome parecido não vale).
	 */
	public static boolean isPerson(PersonType reported) {
		return reported != PersonType.COMPANY;
	}

	/** {@code shorter} parece {@code longer} cortado pelo banco (chaves normalizadas). */
	public static boolean truncationOf(String shorter, String longer) {
		return shorter.length() >= MIN_TRUNCATION && shorter.length() < longer.length() && longer.startsWith(shorter);
	}

	/** O começo comum de dois nomes normalizados, sem espaço sobrando ("AURORA"). */
	public static String commonStart(String a, String b) {
		int n = 0;
		while (n < a.length() && n < b.length() && a.charAt(n) == b.charAt(n)) {
			n++;
		}
		return a.substring(0, n).strip();
	}
}
