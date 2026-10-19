package dev.financas.sources.web.connection;

import java.time.Instant;
import java.util.List;

import dev.financas.sources.domain.connection.AccountLink;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceKind;
import dev.financas.sources.domain.snapshot.AccountKind;

/**
 * Uma conexão para a tela: o estado, se há credencial (e onde ela fica) e o mapa de contas.
 *
 * @param credentials     {@code CONFIGURED} ou {@code MISSING} (nunca a credencial)
 * @param credentialsFile o arquivo das credenciais que o Cofre lê ({@code cofre.pluggy.credentials-file})
 */
record ConnectionView(long id, SourceKind source, String itemId, ConnectionStatus status, String statusLabel,
		String statusDetail, Instant lastSyncAt, Instant sourceUpdatedAt, String credentials, String credentialsFile,
		List<AccountView> accounts) {

	static ConnectionView of(Connection connection, boolean credentialsConfigured, String credentialsFile) {
		return new ConnectionView(connection.id(), connection.source(), connection.externalId(), connection.status(),
				connection.status().label(), connection.statusDetail(), connection.lastSyncAt(),
				connection.sourceUpdatedAt(), credentialsConfigured ? "CONFIGURED" : "MISSING", credentialsFile,
				connection.accounts().stream().map(AccountView::of).toList());
	}

	/** @param accountId a conta do Livro; nula = ignorada */
	record AccountView(String externalId, AccountKind kind, String name, Long accountId) {

		static AccountView of(AccountLink link) {
			return new AccountView(link.externalId(), link.kind(), link.name(), link.accountId());
		}
	}
}
