package dev.financas.insights.domain.search;

import dev.financas.ledger.domain.transaction.Nature;

/**
 * Os filtros da tela Transações. Ausente (nulo) não filtra.
 *
 * @param query         texto procurado (sem caixa e sem acento) no nome, no favorecido, no nome
 *                      informado, na descrição, na anotação e no valor
 * @param categoryId    a contrapartida, com as subcategorias dela
 * @param nature        alguma parte da transação tem essa natureza
 * @param extraordinary marcada como extraordinária (ou não)
 * @param pending       pendente de classificação (ou não)
 * @param payeeId       o favorecido cadastrado (com todos os nomes juntados nele)
 * @param provisional   só as ainda não efetivadas no banco (algum fato pendente na fonte, como no Mês); falso não
 *                      filtra
 */
public record TransactionFilter(String query, Long categoryId, Nature nature, Boolean extraordinary,
		Boolean pending, Long payeeId, boolean provisional) {

	public static final TransactionFilter NONE = new TransactionFilter(null, null, null, null, null, null, false);

	public TransactionFilter {
		query = query == null || query.isBlank() ? null : query.strip();
	}

	public static TransactionFilter query(String query) {
		return new TransactionFilter(query, null, null, null, null, null, false);
	}
}
