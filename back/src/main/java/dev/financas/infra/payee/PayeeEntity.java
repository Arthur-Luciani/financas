package dev.financas.infra.payee;

import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.payee.Payee;

/**
 * Registro de persistencia de {@link Payee} (tabela {@code payee}), com os nomes do
 * extrato em {@code payee_alias}. As regras sao outro agregado ({@code infra.rule}). Nunca
 * sai de {@code infra}.
 */
@Table("payee")
record PayeeEntity(@Id Long id, String nickname, Long defaultCategoryId, boolean isSelf, Instant createdAt,
		Instant updatedAt, @MappedCollection(idColumn = "payee_id") Set<PayeeAliasEntity> aliases) {

	static PayeeEntity from(Payee payee) {
		return new PayeeEntity(payee.id(), payee.nickname(), payee.defaultCategoryId(), payee.self(),
				payee.createdAt(), payee.updatedAt(),
				payee.aliases().stream().map(PayeeAliasEntity::new).collect(Collectors.toSet()));
	}

	Payee toDomain() {
		return Payee.reconstruct(id, nickname, defaultCategoryId, isSelf,
				aliases.stream().map(PayeeAliasEntity::counterpartyKey).toList(), createdAt, updatedAt);
	}
}
