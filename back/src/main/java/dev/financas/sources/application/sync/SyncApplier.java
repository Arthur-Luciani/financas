package dev.financas.sources.application.sync;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.balance.AnchorsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase.Fact;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.sources.application.connection.ConnectionRepository;
import dev.financas.sources.application.record.LinkedFacts;
import dev.financas.sources.application.record.SourceRecordRepository;
import dev.financas.sources.application.sync.SourceGateway.Fetched;
import dev.financas.sources.application.sync.SyncResult.AccountAnchor;
import dev.financas.sources.domain.connection.AccountNames;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.reconciliation.Outcome;
import dev.financas.sources.domain.reconciliation.Outcome.Created;
import dev.financas.sources.domain.reconciliation.Outcome.Removed;
import dev.financas.sources.domain.reconciliation.Outcome.Revised;
import dev.financas.sources.domain.reconciliation.Outcome.Unchanged;
import dev.financas.sources.domain.reconciliation.Reconciliation;
import dev.financas.sources.domain.reconciliation.ReconciliationPlan;
import dev.financas.sources.domain.record.RecordKind;
import dev.financas.sources.domain.record.SourceRecord;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceBalance;
import dev.financas.sources.domain.snapshot.SourceTransaction;
import dev.financas.sources.domain.snapshot.SyncWindow;

/**
 * Aplica o que a sincronização leu, numa alteração {@code SYNC} (fato, não se desfaz) e numa transação
 * de banco: o mapa de contas (criando a conta do Livro da conta nova), os registros de origem, a
 * conciliação de cada conta e a âncora do retrato, que recalcula o saldo de abertura. Ao fim do
 * alteração, a classificação (ADR-0017) classifica o que chegou, sem as Fontes dependerem dela.
 */
@Component
public class SyncApplier {

	private final ConnectionRepository connections;

	private final SourceRecordRepository records;

	private final LinkedFacts linkedFacts;

	private final SourceFactsUseCase facts;

	private final CreateAccountUseCase createAccount;

	private final AccountRepository accounts;

	private final AnchorsUseCase anchors;

	private final ChangeRecorder recorder;

	private final Clock clock;

	public SyncApplier(ConnectionRepository connections, SourceRecordRepository records, LinkedFacts linkedFacts,
			SourceFactsUseCase facts, CreateAccountUseCase createAccount, AccountRepository accounts,
			AnchorsUseCase anchors, ChangeRecorder recorder, Clock clock) {
		this.connections = connections;
		this.records = records;
		this.linkedFacts = linkedFacts;
		this.facts = facts;
		this.createAccount = createAccount;
		this.accounts = accounts;
		this.anchors = anchors;
		this.recorder = recorder;
		this.clock = clock;
	}

	/** O que foi lido de uma conta acompanhada. */
	public record AccountFetch(Fetched<SourceAccount> account, SyncWindow window,
			List<Fetched<SourceTransaction>> transactions) {
	}

	/** Só o estado da conexão (a fonte não tinha nada novo). */
	@Transactional
	public Connection observe(Connection connection, SourceItem item) {
		return connections.save(connection.observed(item));
	}

	@Transactional
	public SyncResult apply(Connection connection, SourceItem item, List<Fetched<SourceAccount>> sourceAccounts,
			List<AccountFetch> fetches, LocalDate snapshotDay, LocalDate since) {
		Recorded<SyncResult> recorded = recorder.recorded(ChangeCause.SYNC,
				() -> applyInChangeSet(connection, item, sourceAccounts, fetches, snapshotDay, since));
		return recorded.value().withChangeSetId(recorded.changeSetId());
	}

	private SyncResult applyInChangeSet(Connection connection, SourceItem item, List<Fetched<SourceAccount>> sourceAccounts,
			List<AccountFetch> fetches, LocalDate snapshotDay, LocalDate since) {
		Instant now = clock.instant();
		Connection current = connections.save(mapAccounts(connection.observed(item), sourceAccounts, fetches, since));
		Tally tally = new Tally();
		List<AccountAnchor> anchored = new ArrayList<>();
		for (AccountFetch fetch : fetches) {
			long accountId = current.linkOf(fetch.account().externalId()).orElseThrow().accountId();
			SourceRecord accountRecord = records.save(record(current, RecordKind.ACCOUNT, fetch.account(), now));
			List<SourceTransaction> arrived = reconcileAccount(current, accountId, fetch, now, tally);
			SourceAccount account = fetch.account().translated();
			if (account.balance() != null) {
				SourceBalance anchor = account.anchorBefore(snapshotDay, arrived);
				BalanceCheck check = anchors.record(accountId, anchor.date(), anchor.balance(), accountRecord.id())
					.value()
					.checks()
					.stream()
					.filter(c -> c.assertion().date().equals(anchor.date()))
					.findFirst()
					.orElseThrow();
				anchored.add(new AccountAnchor(accountId, check));
			}
		}
		current = connections.save(current.synced(now, item));
		recorder.describe(tally.summary());
		return new SyncResult(current, true, tally.created, tally.revised, tally.removed, anchored,
				tally.removedFromJoined, null);
	}

	/**
	 * Liga as contas novas da fonte ao Livro: a acompanhada ganha uma conta no Livro; as outras ficam
	 * ignoradas. Com o início do histórico escolhido, a conta criada é
	 * acompanhada desde o começo da janela lida (o saldo de abertura fica nesse dia).
	 */
	private Connection mapAccounts(Connection connection, List<Fetched<SourceAccount>> sourceAccounts,
			List<AccountFetch> fetches, LocalDate since) {
		Connection current = connection;
		List<SourceAccount> translated = sourceAccounts.stream()
			.map(Fetched::translated)
			.filter(Objects::nonNull)
			.toList();
		for (SourceAccount account : connection.unlinked(translated)) {
			LocalDate openedOn = since == null ? null
					: fetches.stream()
						.filter(fetch -> fetch.account().externalId().equals(account.externalId()))
						.map(fetch -> fetch.window().from())
						.findFirst()
						.orElse(null);
			Long accountId = Connection.tracks(account) ? createLedgerAccount(account, openedOn).id() : null;
			current = current.linked(account, accountId);
		}
		return current;
	}

	private Account createLedgerAccount(SourceAccount account, LocalDate openedOn) {
		String name = AccountNames.suggest(account, candidate -> accounts.findNameCandidates(Account.normalizeName(candidate))
			.stream()
			.anyMatch(other -> other.name().strip().equalsIgnoreCase(candidate.strip())));
		return createAccount.execute(new CreateAccountUseCase.Command(name, AccountType.CHECKING, null, null,
				account.institution(), account.number(), openedOn))
			.value();
	}

	/** Concilia uma conta e grava o resultado; devolve as transações traduzidas que vieram. */
	private List<SourceTransaction> reconcileAccount(Connection connection, long accountId, AccountFetch fetch,
			Instant now, Tally tally) {
		Map<String, Fetched<SourceTransaction>> byExternalId = new HashMap<>();
		List<SourceTransaction> arrived = new ArrayList<>();
		for (Fetched<SourceTransaction> fetched : fetch.transactions()) {
			if (fetched.translated() == null) {
				records.save(record(connection, RecordKind.TRANSACTION, fetched, now));
			}
			else {
				byExternalId.put(fetched.externalId(), fetched);
				arrived.add(fetched.translated());
			}
		}
		arrived.sort(Comparator.comparing(SourceTransaction::date).thenComparing(SourceTransaction::externalId));
		ReconciliationPlan plan = Reconciliation.reconcile(linkedFacts.of(connection.id(), accountId), arrived,
				fetch.window().removalRange());
		for (Outcome outcome : plan.outcomes()) {
			switch (outcome) {
				case Created created -> {
					SourceTransaction fact = created.fact();
					Transaction tx = facts.arrive(accountId, factOf(fact), fact.suggestedNote());
					link(connection, byExternalId.get(fact.externalId()), tx.facts().getFirst().id(), now);
					tally.created++;
				}
				case Revised revised -> {
					facts.revise(revised.entryId(), factOf(revised.fact()));
					link(connection, byExternalId.get(revised.fact().externalId()), revised.entryId(), now);
					tally.revised++;
				}
				case Unchanged unchanged -> link(connection, byExternalId.get(unchanged.fact().externalId()),
						unchanged.entryId(), now);
				case Removed removed -> {
					facts.remove(removed.entryId());
					tally.removed++;
				}
			}
		}
		tally.removedFromJoined.addAll(plan.removedFromJoined());
		return arrived;
	}

	private void link(Connection connection, Fetched<SourceTransaction> fetched, long entryId, Instant now) {
		records.save(record(connection, RecordKind.TRANSACTION, Objects.requireNonNull(fetched), now).linkedTo(entryId));
	}

	private static SourceRecord record(Connection connection, RecordKind kind, Fetched<?> fetched, Instant now) {
		return SourceRecord.received(connection.id(), kind, fetched.externalId(), fetched.providerId(),
				fetched.payload(), now);
	}

	private static Fact factOf(SourceTransaction tx) {
		return new Fact(tx.amount(), tx.date(), tx.status(), tx.channel(), tx.description(), tx.counterparty());
	}

	/** As contagens da sincronização, para o resultado e o resumo da alteração. */
	private static final class Tally {

		int created;

		int revised;

		int removed;

		final List<Long> removedFromJoined = new ArrayList<>();

		String summary() {
			return "Sincronização: " + count(created, "nova", "novas") + ", " + count(revised, "revisada", "revisadas")
					+ ", " + count(removed, "removida", "removidas");
		}

		private static String count(int n, String one, String many) {
			return n + " " + (n == 1 ? one : many);
		}
	}
}
