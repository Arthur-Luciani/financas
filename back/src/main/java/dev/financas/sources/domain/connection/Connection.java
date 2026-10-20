package dev.financas.sources.domain.connection;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;

/**
 * Uma fonte configurada (ADR-0014, item 8): o item do Pluggy, o estado dele e o mapa das contas da
 * fonte para as contas do Livro. Imutável.
 *
 * @param id              nulo enquanto não gravada
 * @param externalId      o id da conexão na fonte (o item do Pluggy); não é segredo
 * @param statusDetail    o que a fonte disse sobre o estado, para a tela; nulo se nada
 * @param lastSyncAt      a última sincronização que terminou; nula se nunca
 * @param sourceUpdatedAt a última atualização da fonte que o Cofre já leu; só avança
 */
public record Connection(Long id, SourceKind source, String externalId, ConnectionStatus status, String statusDetail,
		Instant lastSyncAt, Instant sourceUpdatedAt, List<AccountLink> accounts) {

	public Connection {
		Objects.requireNonNull(source, "source must not be null");
		if (externalId == null || externalId.isBlank()) {
			throw new IllegalArgumentException("Informe o id do item da conexão");
		}
		externalId = externalId.strip();
		Objects.requireNonNull(status, "status must not be null");
		accounts = List.copyOf(accounts);
	}

	/**
	 * Depois deste tempo sem o Pluggy atualizar, a fonte é dada como parada: o Meu Pluggy atualiza a cada
	 * 24 h, mas só a pessoa consegue forçar (o item recusa o {@code PATCH}); a folga cobre um atraso.
	 */
	public static final Duration STALE_AFTER = Duration.ofHours(36);

	/** Nova conexão com um item do Pluggy, ainda sem sincronizar. */
	public static Connection pluggy(String itemId) {
		return new Connection(null, SourceKind.PLUGGY, itemId, ConnectionStatus.NEW, null, null, null, List.of());
	}

	/** O Cofre acompanha este tipo de conta? Por enquanto, só a conta corrente. */
	public static boolean tracks(SourceAccount account) {
		return account.kind() == AccountKind.CHECKING;
	}

	/**
	 * A fonte tem algo que o Cofre ainda não leu? Sempre, antes da primeira sincronização; depois,
	 * quando a fonte terminou uma atualização mais nova que a última lida. Nunca enquanto ela está
	 * atualizando.
	 */
	public boolean hasNewData(SourceItem item) {
		if (item.status() == ConnectionStatus.UPDATING) {
			return false;
		}
		if (lastSyncAt == null) {
			return true;
		}
		return item.updatedAt() != null && (sourceUpdatedAt == null || item.updatedAt().isAfter(sourceUpdatedAt));
	}

	/**
	 * Há quanto tempo o Pluggy não atualiza a fonte, se passou de {@link #STALE_AFTER}; nulo se está em
	 * dia ou se o Cofre ainda não leu nenhuma atualização.
	 */
	public Duration stoppedFor(Instant now) {
		if (sourceUpdatedAt == null) {
			return null;
		}
		Duration since = Duration.between(sourceUpdatedAt, now);
		return since.compareTo(STALE_AFTER) > 0 ? since : null;
	}

	/** Toma o estado que a fonte informa agora. */
	public Connection observed(SourceItem item) {
		return new Connection(id, source, externalId, item.status(), item.detail(), lastSyncAt, sourceUpdatedAt,
				accounts);
	}

	/** A sincronização terminou em {@code at}, tendo lido a fonte como {@code item}. */
	public Connection synced(Instant at, SourceItem item) {
		Instant updated = sourceUpdatedAt;
		if (item.updatedAt() != null && (updated == null || item.updatedAt().isAfter(updated))) {
			updated = item.updatedAt();
		}
		return new Connection(id, source, externalId, item.status(), item.detail(), at, updated, accounts);
	}

	/**
	 * A sincronização lê esta conta? Se o tipo é acompanhado e o mapa não a ignorou (um vínculo não
	 * muda, mesmo que a fonte passe a informar outro tipo).
	 */
	public boolean follows(SourceAccount account) {
		return tracks(account) && linkOf(account.externalId()).map(AccountLink::tracked).orElse(true);
	}

	public Optional<AccountLink> linkOf(String accountExternalId) {
		return accounts.stream().filter(link -> link.externalId().equals(accountExternalId)).findFirst();
	}

	/** As contas da fonte que ainda não estão no mapa. */
	public List<SourceAccount> unlinked(List<SourceAccount> sourceAccounts) {
		return sourceAccounts.stream().filter(account -> linkOf(account.externalId()).isEmpty()).toList();
	}

	/**
	 * Põe a conta da fonte no mapa: ligada à conta do Livro, ou ignorada ({@code accountId} nulo). Um
	 * vínculo que já existe não muda.
	 *
	 * @throws IllegalArgumentException se o tipo da conta não é acompanhado e veio uma conta do Livro
	 */
	public Connection linked(SourceAccount account, Long accountId) {
		if (accountId != null && !tracks(account)) {
			throw new IllegalArgumentException("O Cofre ainda não acompanha contas desse tipo");
		}
		if (linkOf(account.externalId()).isPresent()) {
			return this;
		}
		List<AccountLink> next = new ArrayList<>(accounts);
		next.add(new AccountLink(account.externalId(), account.kind(), account.name(), accountId));
		return new Connection(id, source, externalId, status, statusDetail, lastSyncAt, sourceUpdatedAt, next);
	}

	public Connection withId(Long newId) {
		return new Connection(newId, source, externalId, status, statusDetail, lastSyncAt, sourceUpdatedAt, accounts);
	}
}
