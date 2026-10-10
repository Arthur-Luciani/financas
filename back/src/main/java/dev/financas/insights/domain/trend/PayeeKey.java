package dev.financas.insights.domain.trend;

/**
 * Quem recebeu, para juntar "quem mais pesa" (ADR-0013, item 5): o favorecido gravado, senão o nome.
 *
 * @param payeeId o favorecido do cadastro; nulo sem cadastro
 * @param name    o nome do favorecido, ou o da transação
 */
public record PayeeKey(Long payeeId, String name) {
}
