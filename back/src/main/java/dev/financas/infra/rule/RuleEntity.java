package dev.financas.infra.rule;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.rule.CategorizationRule;

/** Registro de persistencia de {@link CategorizationRule} (tabela {@code categorization_rule}). */
@Table("categorization_rule")
record RuleEntity(@Id Long id, String counterpartyKey, long categoryId, Instant createdAt, Instant updatedAt) {

	static RuleEntity from(CategorizationRule rule) {
		return new RuleEntity(rule.id(), rule.counterpartyKey(), rule.categoryId(), rule.createdAt(),
				rule.updatedAt());
	}

	CategorizationRule toDomain() {
		return CategorizationRule.reconstruct(id, counterpartyKey, categoryId, createdAt, updatedAt);
	}
}
