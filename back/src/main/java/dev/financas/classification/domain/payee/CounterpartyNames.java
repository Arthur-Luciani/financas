package dev.financas.classification.domain.payee;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import dev.financas.ledger.domain.transaction.PersonType;

/**
 * O nome da contraparte: a chave normalizada com que regras e favorecidos comparam nomes, os
 * intermediários de pagamento (genéricos) e a heurística de pessoa × empresa (ADR-0002, ADR-0008).
 */
public final class CounterpartyNames {

	private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

	private static final Pattern NOT_ALNUM = Pattern.compile("[^A-Z0-9]+");

	/** Intermediários que agregam compras diferentes: nunca dá para aprender uma conta. */
	private static final Set<String> GENERIC = Set.of("PIX MARKETPLACE", "MERCADO PAGO", "PAGSEGURO", "PICPAY");

	/**
	 * Palavras que indicam empresa. Nomes de Pix vêm cortados pelo banco ("REK PARKING EMPREENDIMENT"),
	 * então alguns marcadores são prefixos.
	 */
	private static final List<String> COMPANY_MARKERS = List.of("LTDA", "EIRELI", "EPP", "ME", "MEI", "CIA", "COM",
			"BRASIL", "TECNOLOGIA", "EMPREEND", "PARTICIPA", "COMERCI", "SERVICO", "PAGAMENTO", "INSTITUICAO", "BANCO",
			"RESTAURANTE", "SUPERMERC", "MERCADO", "POSTO", "PARKING", "ESTACIONAMENTO", "SHOPPING", "LOJA",
			"FARMACIA", "DROGARIA", "BAR", "LANCHONETE", "PADARIA", "ACADEMIA", "ESCOLA", "CLINICA", "HOSPITAL",
			"MARKETPLACE", "DIGITAL", "INTERNET", "TELECOM", "ENERGIA", "SANEAMENTO", "SEGUROS", "ASSOCIACAO");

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

	public static boolean isGeneric(String key) {
		return key != null && GENERIC.contains(key);
	}

	/**
	 * Heurística: parece nome de pessoa (2 a 6 palavras só de letras, sem marcador de empresa nem
	 * "S A"). Só vale quando a fonte não diz o tipo ({@link #isPerson}).
	 */
	// O split sem limite de propósito: o espaço no fim de uma chave não conta como palavra.
	@SuppressWarnings("StringSplitter")
	public static boolean looksLikePerson(String key) {
		if (key == null) {
			return false;
		}
		String[] words = key.split(" ");
		if (words.length < 2 || words.length > 6 || key.contains(" S A") || key.endsWith(" SA")) {
			return false;
		}
		for (String word : words) {
			if (!word.chars().allMatch(Character::isLetter)) {
				return false;
			}
			for (String marker : COMPANY_MARKERS) {
				if (word.equals(marker) || (marker.length() >= 5 && word.startsWith(marker))) {
					return false;
				}
			}
		}
		return true;
	}

	/** A contraparte é uma pessoa? O tipo informado pela fonte vence; sem ele, a heurística. */
	public static boolean isPerson(PersonType reported, String name) {
		if (reported != null) {
			return reported == PersonType.INDIVIDUAL;
		}
		return looksLikePerson(key(name));
	}

	/** {@code shorter} parece {@code longer} cortado pelo banco (chaves normalizadas). */
	public static boolean truncationOf(String shorter, String longer) {
		return shorter.length() >= MIN_TRUNCATION && shorter.length() < longer.length() && longer.startsWith(shorter);
	}
}
