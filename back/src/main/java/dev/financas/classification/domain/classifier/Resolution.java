package dev.financas.classification.domain.classifier;

import dev.financas.classification.domain.payee.PayeeNameSource;

/**
 * O que o cadastro resolve para uma transação, gravado junto dela para as telas e consultas só lerem
 * (ADR-0012, item 9; ADR-0017). Não é decisão: refeita ao fim de cada alteração, fora do histórico.
 *
 * @param payeeId             o favorecido resolvido; nulo se não há
 * @param payeeName           o nome do favorecido (apelido > nome do CNPJ > nome informado, ADR-0046); nulo sem nenhum
 * @param payeeNameSource     de onde vem o {@code payeeName}; nulo quando ele é nulo
 * @param name                o nome mostrado
 * @param nameRuleId          a regra que dá o nome
 * @param accountRuleId       a primeira regra que casa e dá conta (mesmo numa manual: é a que a
 *                            correção edita)
 * @param extraordinaryRuleId a primeira regra que casa e marca extraordinário
 * @param counterpartyKey     a chave do nome que a fonte informa ({@code CounterpartyNames.key}), com favorecido ou sem;
 *                            nula sem nome informado. Sem favorecido, é a identidade da contraparte (#574, ADR-0055)
 */
public record Resolution(Long payeeId, String payeeName, PayeeNameSource payeeNameSource, String name, NameSource nameSource, Long nameRuleId,
		Long accountRuleId, Long extraordinaryRuleId, String counterpartyKey) {

	/**
	 * Quem está do outro lado, como {@link Classifier#identityOf}: o favorecido ({@code payee:3}), senão a chave do
	 * nome informado ({@code key:ZAMP S A}); nula sem nenhum dos dois.
	 */
	public String identity() {
		if (payeeId != null) {
			return "payee:" + payeeId;
		}
		return counterpartyKey == null ? null : "key:" + counterpartyKey;
	}
}
