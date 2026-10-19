package dev.financas.insights.domain.search;

/**
 * O que a classificação resolveu para a transação e entra na busca (a resolução gravada).
 *
 * @param name      o nome mostrado
 * @param payeeName o favorecido; nulo se não há
 * @param payeeId   o id do favorecido cadastrado; nulo se não há
 */
public record SearchLabels(String name, String payeeName, Long payeeId) {
}
