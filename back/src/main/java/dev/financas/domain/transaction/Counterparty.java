package dev.financas.domain.transaction;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Regras sobre o favorecido/estabelecimento de uma transacao: a chave normalizada usada
 * pelas regras aprendidas e a heuristica de "vale lembrar por padrao?".
 */
public final class Counterparty {

	private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

	private static final Pattern NOT_ALNUM = Pattern.compile("[^A-Z0-9]+");

	/** Favorecidos que agregam compras diferentes - nunca da para aprender uma categoria. */
	private static final Set<String> GENERIC = Set.of("PIX MARKETPLACE", "MERCADO PAGO", "PAGSEGURO", "PICPAY");

	/**
	 * Palavras que indicam empresa. Nomes de Pix vem truncados pelo banco ("REK PARKING
	 * EMPREENDIMENT"), entao alguns marcadores sao prefixos.
	 */
	private static final List<String> COMPANY_MARKERS = List.of("LTDA", "EIRELI", "EPP", "ME", "MEI", "CIA", "COM",
			"BRASIL", "TECNOLOGIA", "EMPREEND", "PARTICIPA", "COMERCI", "SERVICO", "PAGAMENTO", "INSTITUICAO", "BANCO",
			"RESTAURANTE", "SUPERMERC", "MERCADO", "POSTO", "PARKING", "ESTACIONAMENTO", "SHOPPING", "LOJA",
			"FARMACIA", "DROGARIA", "BAR", "LANCHONETE", "PADARIA", "ACADEMIA", "ESCOLA", "CLINICA", "HOSPITAL",
			"MARKETPLACE", "DIGITAL", "INTERNET", "TELECOM", "ENERGIA", "SANEAMENTO", "SEGUROS", "ASSOCIACAO");

	private Counterparty() {
	}

	/**
	 * Chave usada pelas regras: maiusculas, sem acento e com espacos/pontuacao colapsados.
	 * "Matheus  Henrique" e "MATHEUS HENRIQUE" viram a mesma chave; "ZP* BLUVERDE" e
	 * "ZP. BLUVERDE" tambem. Nulo se nao ha favorecido.
	 */
	public static String key(String counterparty) {
		if (counterparty == null || counterparty.isBlank()) {
			return null;
		}
		String noAccents = DIACRITICS.matcher(Normalizer.normalize(counterparty, Normalizer.Form.NFD)).replaceAll("");
		String key = NOT_ALNUM.matcher(noAccents.toUpperCase(Locale.ROOT)).replaceAll(" ").strip();
		return key.isEmpty() ? null : key;
	}

	public static boolean isGeneric(String key) {
		return key != null && GENERIC.contains(key);
	}

	/**
	 * Heuristica: parece nome de pessoa (2 a 6 palavras so de letras, sem marcador de
	 * empresa nem "S A"). So define o padrao do "lembrar" na revisao - o usuario sempre
	 * pode mudar.
	 */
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
}
