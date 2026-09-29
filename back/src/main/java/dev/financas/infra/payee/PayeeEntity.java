package dev.financas.infra.payee;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.payee.Payee;

/**
 * Registro de persistencia de {@link Payee} (tabela {@code payee}), com os nomes do
 * extrato em {@code payee_alias} e as regras em {@code payee_rule}. Nunca sai de
 * {@code infra}.
 */
@Table("payee")
record PayeeEntity(@Id Long id, String nickname, Long defaultCategoryId, boolean isSelf, Instant createdAt,
		Instant updatedAt, @MappedCollection(idColumn = "payee_id") Set<PayeeAliasEntity> aliases,
		@MappedCollection(idColumn = "payee_id", keyColumn = "position") List<PayeeRuleEntity> rules) {

	static PayeeEntity from(Payee payee) {
		return new PayeeEntity(payee.id(), payee.nickname(), payee.defaultCategoryId(), payee.self(),
				payee.createdAt(), payee.updatedAt(),
				payee.aliases().stream().map(PayeeAliasEntity::new).collect(Collectors.toSet()),
				payee.rules().stream().map(r -> PayeeRuleEntity.from(r, payee.updatedAt())).toList());
	}

	Payee toDomain() {
		return Payee.reconstruct(id, nickname, defaultCategoryId, isSelf,
				aliases.stream().map(PayeeAliasEntity::counterpartyKey).toList(),
				rules.stream().map(PayeeRuleEntity::toDomain).toList(), createdAt, updatedAt);
	}
}
