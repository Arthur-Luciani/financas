package dev.financas.classification.domain.classifier;

/**
 * O que o cadastro resolve para uma transação, gravado junto dela para as telas e consultas só lerem
 * (ADR-0012, item 9; ADR-0017). Não é decisão: refeita ao fim de cada lote, fora do histórico.
 *
 * @param payeeId             o favorecido resolvido; nulo se não há
 * @param payeeName           o nome do favorecido: o apelido, senão o nome informado; nulo sem ambos
 * @param name                o nome mostrado
 * @param nameRuleId          a regra que dá o nome
 * @param accountRuleId       a primeira regra que casa e dá conta (mesmo numa manual: é a que a
 *                            correção edita)
 * @param extraordinaryRuleId a primeira regra que casa e marca extraordinário
 */
public record Resolution(Long payeeId, String payeeName, String name, NameSource nameSource, Long nameRuleId,
		Long accountRuleId, Long extraordinaryRuleId) {
}
