package dev.financas.infra.payee;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.payee.PayeeRule;

/**
 * Uma regra com condicao de um favorecido: tabela {@code payee_rule}, em ordem pela coluna
 * {@code position} (a chave da lista no {@link PayeeEntity}).
 */
@Table("payee_rule")
record PayeeRuleEntity(String direction, BigDecimal amountMin, BigDecimal amountMax, String description,
		String title, Long categoryId, Instant createdAt, Instant updatedAt) {

	static PayeeRuleEntity from(PayeeRule rule, Instant now) {
		return new PayeeRuleEntity(rule.direction() == null ? null : rule.direction().name(), rule.amountMin(),
				rule.amountMax(), rule.description(), rule.title(), rule.categoryId(), now, now);
	}

	PayeeRule toDomain() {
		return new PayeeRule(direction == null ? null : PayeeRule.Direction.valueOf(direction), amountMin, amountMax,
				description, title, categoryId);
	}
}
