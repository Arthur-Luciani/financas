package dev.financas.infra.payee;

import org.springframework.data.relational.core.mapping.Table;

/** Um nome do extrato (chave normalizada) de um favorecido: tabela {@code payee_alias}. */
@Table("payee_alias")
record PayeeAliasEntity(String counterpartyKey) {
}
