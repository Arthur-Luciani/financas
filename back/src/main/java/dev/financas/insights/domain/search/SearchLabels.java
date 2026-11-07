package dev.financas.insights.domain.search;

/**
 * O que a classificação resolveu para a transação e entra na busca (a resolução gravada).
 *
 * @param name      o nome mostrado
 * @param nameSource de onde vem o nome ({@code MANUAL}, {@code RULE}, {@code NICKNAME} ou {@code REPORTED})
 * @param payeeName o favorecido; nulo se não há
 * @param payeeId   o id do favorecido cadastrado; nulo se não há
 */
public record SearchLabels(String name, String nameSource, String payeeName, Long payeeId) {
}
