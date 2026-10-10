package dev.financas.sources.domain.connection;

import java.util.Objects;

import dev.financas.sources.domain.snapshot.AccountKind;

/**
 * Uma conta da fonte no mapa da conexão (ADR-0014, item 8).
 *
 * @param externalId o id da conta na fonte
 * @param name       o nome que a fonte dá, para a tela
 * @param accountId  a conta do Livro; nula = ignorada (o Cofre não acompanha esse tipo ainda)
 */
public record AccountLink(String externalId, AccountKind kind, String name, Long accountId) {

	public AccountLink {
		Objects.requireNonNull(externalId, "externalId must not be null");
		Objects.requireNonNull(kind, "kind must not be null");
	}

	public boolean tracked() {
		return accountId != null;
	}
}
