package dev.financas.application.review;

import java.util.List;

/**
 * O que uma decisao na revisao mudou - exatamente o que o "desfazer" precisa reverter.
 *
 * @param transactionIds transacoes categorizadas (a escolhida + as iguais que sairam junto)
 * @param createdRuleId  regra criada por esta decisao; nulo se nenhuma foi criada
 * @param titleChanged   a decisao mudou o nome da transacao escolhida (a primeira de
 *                       {@code transactionIds})
 * @param previousTitle  o nome que ela tinha antes; nulo se nao tinha
 */
public record ReviewResult(List<Long> transactionIds, Long createdRuleId, boolean titleChanged,
		String previousTitle) {
}
