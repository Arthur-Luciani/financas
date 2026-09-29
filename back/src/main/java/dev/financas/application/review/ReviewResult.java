package dev.financas.application.review;

import java.util.List;

/**
 * O que uma decisao na revisao mudou - exatamente o que o "desfazer" precisa reverter.
 *
 * @param transactionIds transacoes categorizadas (a escolhida + as iguais que sairam junto)
 * @param createdRuleId  regra criada por esta decisao; nulo se nenhuma foi criada
 */
public record ReviewResult(List<Long> transactionIds, Long createdRuleId) {
}
