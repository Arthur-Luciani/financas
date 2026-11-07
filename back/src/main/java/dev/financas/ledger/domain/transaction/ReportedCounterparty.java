package dev.financas.ledger.domain.transaction;

/**
 * A contraparte do lançamento de fato como a fonte informou (ADR-0014, item 7). Quem ela é de
 * verdade (o favorecido) é resolvido pela classificação.
 *
 * @param document   CPF ou CNPJ, se a fonte informou
 * @param personType nulo se a fonte não informou
 * @param account    nula se a fonte não informou
 */
public record ReportedCounterparty(String name, String document, PersonType personType,
		CounterpartyAccount account) {

	private static final int CNPJ_LENGTH = 14;

	/**
	 * O CNPJ completo (14 dígitos, sem máscara) que o documento informado é, só com dígitos; nulo para CPF, documento
	 * mascarado ou sem dígitos. É a única regra do que vale uma consulta de CNPJ (ADR-0046).
	 */
	public static String completeCnpj(String document) {
		if (document == null) {
			return null;
		}
		String kept = document.replaceAll("[^0-9*]", "");
		return kept.length() == CNPJ_LENGTH && !kept.contains("*") ? kept : null;
	}
}
