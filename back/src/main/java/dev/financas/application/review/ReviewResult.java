package dev.financas.application.review;

import java.util.List;

/**
 * O que uma decisao na revisao mudou - exatamente o que o "desfazer" precisa reverter.
 *
 * @param transactionIds transacoes categorizadas que estavam pendentes (a escolhida + as
 *                       do mesmo favorecido que sairam junto)
 * @param titleChanged   a decisao mudou o nome da transacao escolhida (a primeira de
 *                       {@code transactionIds})
 * @param previousTitle  o nome que ela tinha antes; nulo se nao tinha
 * @param payeeChange    o que mudou no cadastro do favorecido ("lembrar"); nulo se nada
 */
public record ReviewResult(List<Long> transactionIds, boolean titleChanged, String previousTitle,
		PayeeChange payeeChange) {

	/**
	 * Mudanca no cadastro do favorecido, com o estado de antes.
	 *
	 * @param payeeId                   o favorecido
	 * @param created                   foi cadastrado por esta decisao (o desfazer apaga)
	 * @param previousNickname          apelido de antes
	 * @param previousDefaultCategoryId categoria padrao de antes
	 * @param ruleAdded                 a decisao pos uma regra na frente das outras
	 *                                  ("sempre que for R$ X"); o desfazer a tira
	 */
	public record PayeeChange(long payeeId, boolean created, String previousNickname,
			Long previousDefaultCategoryId, boolean ruleAdded) {
	}
}
