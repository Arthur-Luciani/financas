package dev.financas.sources.application.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.sources.application.connection.ConnectionRepository;
import dev.financas.sources.application.record.LinkedFacts;
import dev.financas.sources.application.sync.SourceGateway.Fetched;
import dev.financas.sources.domain.connection.AccountLink;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;
import dev.financas.sources.domain.snapshot.SyncWindow;

/**
 * Caso de uso: sincronizar uma conexão (ADR-0014, item 8). Lê a fonte primeiro, fora da transação
 * de banco, e depois aplica tudo numa alteração só ({@link SyncApplier}). Uma sincronização por vez.
 *
 * Sem webhook, quem chama é o usuário ("Sincronizar agora", que lê mesmo sem novidade), a subida
 * do app e a verificação periódica, que só lê as transações quando a fonte atualizou desde a última
 * leitura (no Meu Pluggy, uma vez por dia).
 */
@Component
public class SyncConnectionUseCase {

	/** Quantas conexões por leitura ao sincronizar todas. */
	private static final int SYNC_BATCH = 50;

	private static final Logger log = LoggerFactory.getLogger(SyncConnectionUseCase.class);

	private final ConnectionRepository connections;

	private final SourceGateway gateway;

	private final LinkedFacts linkedFacts;

	private final SyncApplier applier;

	private final Clock clock;

	private final ReentrantLock running = new ReentrantLock();

	public SyncConnectionUseCase(ConnectionRepository connections, SourceGateway gateway, LinkedFacts linkedFacts,
			SyncApplier applier, Clock clock) {
		this.connections = connections;
		this.gateway = gateway;
		this.linkedFacts = linkedFacts;
		this.applier = applier;
		this.clock = clock;
	}

	/**
	 * Sincroniza uma conexão com a fonte.
	 *
	 * @param force lê as transações mesmo sem novidade na fonte ("Sincronizar agora")
	 * @throws IllegalStateException se não há credencial ou já há uma sincronização em andamento
	 * @throws SourceException       se a fonte falhou
	 */
	public SyncResult sync(long connectionId, boolean force) {
		if (!running.tryLock()) {
			throw new IllegalStateException("Já há uma sincronização em andamento");
		}
		try {
			return syncLocked(connections.findExisting(connectionId), force);
		}
		finally {
			running.unlock();
		}
	}

	/**
	 * Sincroniza todas as conexões (a subida e a verificação periódica): sem credencial, não faz
	 * nada; a falha de uma conexão vai para o log e não impede as outras.
	 */
	public List<SyncResult> syncAll(boolean force) {
		if (!gateway.configured() || !running.tryLock()) {
			return List.of();
		}
		try {
			List<SyncResult> results = new ArrayList<>();
			// em lotes pela chave: nenhuma lista sem limite (#558, etapa 6)
			long after = 0;
			List<Connection> batch = connections.findBatch(after, SYNC_BATCH);
			while (!batch.isEmpty()) {
				for (Connection connection : batch) {
					try {
						results.add(syncLocked(connection, force));
					}
					catch (RuntimeException e) {
						log.warn("Sincronização da conexão {} falhou: {}", connection.id(), e.getMessage());
					}
					after = connection.id();
				}
				batch = connections.findBatch(after, SYNC_BATCH);
			}
			return results;
		}
		finally {
			running.unlock();
		}
	}

	/**
	 * Espera a sincronização em andamento terminar, por no máximo {@code max} (a atualização do app
	 * não para o serviço no meio de uma).
	 *
	 * @return se nenhuma ficou em andamento
	 */
	public boolean awaitIdle(Duration max) {
		try {
			if (!running.tryLock(max.toMillis(), TimeUnit.MILLISECONDS)) {
				return false;
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
		running.unlock();
		return true;
	}

	private SyncResult syncLocked(Connection connection, boolean force) {
		if (!gateway.configured()) {
			throw new IllegalStateException("Credenciais do Pluggy não configuradas: defina PLUGGY_CLIENT_ID e "
					+ "PLUGGY_CLIENT_SECRET, ou crie " + gateway.credentialsLocation() + " com clientId e clientSecret");
		}
		SourceItem item = gateway.item(connection.externalId());
		if (item.status() == ConnectionStatus.UPDATING) {
			// o que a fonte tem pode estar pela metade: ler agora removeria o que só não chegou ainda
			Connection observed = applier.observe(connection, item);
			if (force) {
				throw new IllegalStateException("O Pluggy está atualizando a conexão agora: tente de novo em alguns minutos");
			}
			return SyncResult.unread(observed);
		}
		if (!force && !connection.hasNewData(item)) {
			return SyncResult.unread(applier.observe(connection, item));
		}
		LocalDate today = LocalDate.now(clock.withZone(gateway.zone()));
		LocalDate since = gateway.historyStart();
		List<Fetched<SourceAccount>> accounts = gateway.accounts(connection.externalId());
		List<SyncApplier.AccountFetch> fetches = new ArrayList<>();
		for (Fetched<SourceAccount> account : accounts) {
			if (account.translated() != null && connection.follows(account.translated())) {
				SyncWindow window = windowFor(connection, account.translated(), today, since);
				// o que é de antes do início do histórico fica de fora (a fonte filtra em UTC)
				List<Fetched<SourceTransaction>> transactions = gateway.transactions(account.externalId(), window.from())
					.stream()
					.filter(t -> t.translated() == null || SyncWindow.withinHistory(t.translated().date(), since))
					.toList();
				fetches.add(new SyncApplier.AccountFetch(account, window, transactions));
			}
		}
		LocalDate snapshotDay = item.updatedAt() == null ? today
				: LocalDate.ofInstant(item.updatedAt(), gateway.zone());
		return applier.apply(connection, item, accounts, fetches, snapshotDay, since);
	}

	/** A conta nova lê o histórico inteiro; a conhecida, a janela das revisões. */
	private SyncWindow windowFor(Connection connection, SourceAccount account, LocalDate today, LocalDate since) {
		Optional<Long> accountId = connection.linkOf(account.externalId()).map(AccountLink::accountId);
		if (accountId.isEmpty()) {
			return SyncWindow.first(today, since);
		}
		return SyncWindow.next(today, linkedFacts.oldestOpenPending(connection.id(), accountId.get()).orElse(null));
	}
}
