package dev.financas.application.rule;

import java.math.BigDecimal;
import java.util.Set;

import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Uma regra como a API a mostra e recebe: plana, com as condicoes de texto em operador e
 * texto separados. Na leitura, {@code matchCount} diz quantas transacoes seguem a regra.
 *
 * @param counterpartyOp {@code IS}, {@code CONTAINS} ou {@code STARTS_WITH}; nulo sem a
 *                       condicao
 * @param kinds          tipos aceitos; nulo ou vazio = qualquer
 * @param matchCount     so na leitura; nulo onde nao se aplica
 */
public record RuleView(Long id, Integer priority, Boolean enabled, Long payeeId, TextMatch.Op counterpartyOp,
		String counterpartyText, TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds,
		Rule.Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax,
		String title, Long categoryId, Boolean extraordinary, Integer matchCount) {

	public static RuleView of(Rule r) {
		return of(r, null);
	}

	public static RuleView of(Rule r, Integer matchCount) {
		TextMatch c = r.counterparty();
		TextMatch d = r.description();
		return new RuleView(r.id(), r.priority(), r.enabled(), r.payeeId(), c == null ? null : c.op(),
				c == null ? null : c.text(), d == null ? null : d.op(), d == null ? null : d.text(), r.kinds(),
				r.direction(), r.amountMin(), r.amountMax(), r.dayMin(), r.dayMax(), r.title(), r.categoryId(),
				r.extraordinary(), matchCount);
	}

	/** A regra de dominio; id e prioridade vem de quem grava, ligada se nao dito. */
	public Rule toDomain() {
		return new Rule(id, priority == null ? 0 : priority, enabled == null || enabled, payeeId,
				TextMatch.of(counterpartyOp, counterpartyText), TextMatch.of(descriptionOp, descriptionText), kinds,
				direction, amountMin, amountMax, dayMin, dayMax, title, categoryId, Boolean.TRUE.equals(extraordinary));
	}
}
