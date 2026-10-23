package dev.financas.sources.web.connection;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import dev.financas.sources.domain.connection.AccountLink;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceKind;
import dev.financas.sources.domain.snapshot.AccountKind;
import org.jspecify.annotations.Nullable;

/**
 * Uma conexão para a tela: o estado, se há credencial (e onde ela fica) e o mapa de contas.
 *
 * @param credentials     {@code CONFIGURED} ou {@code MISSING} (nunca a credencial)
 * @param credentialsFile o arquivo das credenciais que o Cofre lê ({@code cofre.pluggy.credentials-file})
 * @param stoppedForHours há quantas horas o Pluggy não atualiza a fonte, se passou de
 *                        {@link Connection#STALE_AFTER}; nulo se está em dia
 */
record ConnectionView(long id, SourceKind source, String itemId, ConnectionStatus status, String statusLabel,
		@Nullable String statusDetail, @Nullable Instant lastSyncAt, @Nullable Instant sourceUpdatedAt, String credentials, String credentialsFile,
		@Nullable Long stoppedForHours, List<AccountView> accounts) {

	static ConnectionView of(Connection connection, boolean credentialsConfigured, String credentialsFile,
			Instant now) {
		Duration stopped = connection.stoppedFor(now);
		return new ConnectionView(connection.id(), connection.source(), connection.externalId(), connection.status(),
				connection.status().label(), connection.statusDetail(), connection.lastSyncAt(),
				connection.sourceUpdatedAt(), credentialsConfigured ? "CONFIGURED" : "MISSING", credentialsFile,
				stopped == null ? null : stopped.toHours(), connection.accounts().stream().map(AccountView::of).toList());
	}

	/** @param accountId a conta do Livro; nula = ignorada */
	record AccountView(String externalId, AccountKind kind, String name, @Nullable Long accountId) {

		static AccountView of(AccountLink link) {
			return new AccountView(link.externalId(), link.kind(), link.name(), link.accountId());
		}
	}
}
