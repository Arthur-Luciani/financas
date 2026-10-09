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
}
