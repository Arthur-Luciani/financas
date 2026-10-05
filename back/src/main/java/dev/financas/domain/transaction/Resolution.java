package dev.financas.domain.transaction;

import java.util.Objects;

/**
 * O que o cadastro (regras e favorecidos) resolve para uma transacao, gravado junto dela
 * (ADR-0012, item 9): a tela e as consultas leem isto, sem recalcular. Nao e decisao do
 * usuario (o historico guarda as decisoes e o cadastro); e refeito ao fim de cada lote.
 *
 * @param payeeId             favorecido cadastrado; nulo se a chave nao tem cadastro
 * @param payeeName           o nome do favorecido: o apelido ou o do extrato
 * @param name                o nome mostrado: o dado pelo usuario, o da regra, o apelido
 *                            ou o do extrato
 * @param nameSource          de onde veio {@code name}
 * @param nameRuleId          a primeira regra que casa e da nome
 * @param categoryRuleId      a primeira regra que casa e da categoria (inclusive numa
 *                            transacao {@code MANUAL}: e a que a sidebar edita)
 * @param extraordinaryRuleId a primeira regra que casa e marca extraordinario
 */
public record Resolution(Long payeeId, String payeeName, String name, NameSource nameSource, Long nameRuleId,
		Long categoryRuleId, Long extraordinaryRuleId) {

	public Resolution {
		Objects.requireNonNull(payeeName, "payeeName must not be null");
		Objects.requireNonNull(name, "name must not be null");
		Objects.requireNonNull(nameSource, "nameSource must not be null");
	}

	/** A regra que a transacao segue: a da categoria, senao a do nome, senao a do extraordinario. */
	public Long followedRuleId() {
		return categoryRuleId != null ? categoryRuleId : nameRuleId != null ? nameRuleId : extraordinaryRuleId;
	}

	/** A transacao segue a regra (dela vem o nome, a categoria ou o extraordinario)? */
	public boolean follows(long ruleId) {
		return Objects.equals(categoryRuleId, ruleId) || Objects.equals(nameRuleId, ruleId)
				|| Objects.equals(extraordinaryRuleId, ruleId);
	}
}
