package dev.financas.sources.application.sync;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.balance.AnchorsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase.Arrival;
import dev.financas.ledger.application.transaction.SourceFactsUseCase.Fact;
import dev.financas.ledger.application.transaction.SourceFactsUseCase.Revision;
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

	/** Quantos nomes da conta nova são conferidos numa leitura só. */
	private static final int NAME_TRIES = 5;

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
		// os nomes das primeiras tentativas numa leitura só; passar delas (raro) pergunta um a um. Comparados como o
		// Livro os grava (normalizeName), para o nome que ele recusaria não parecer livre
		List<String> tries = AccountNames.tries(account, NAME_TRIES);
		Set<String> taken = new HashSet<>();
		accounts.findNameCandidates(tries.stream().map(Account::normalizeName).toList())
			.forEach(other -> taken.add(AccountNames.key(other.name())));
		String name = AccountNames.suggest(account, candidate -> {
			String normalized = Account.normalizeName(candidate);
			if (tries.contains(candidate)) {
				return taken.contains(AccountNames.key(normalized));
			}
			return accounts.findNameCandidates(normalized)
				.stream()
				.anyMatch(other -> AccountNames.key(other.name()).equals(AccountNames.key(normalized)));
		});
		return createAccount.execute(new CreateAccountUseCase.Command(name, AccountType.CHECKING, null, null,
				account.institution(), account.number(), openedOn))
			.value();
	}

	/**
	 * Concilia uma conta e grava o resultado de uma vez (#565, etapa 4): os fatos numa gravação só
	 * ({@link SourceFactsUseCase#applyAll}) e os registros de origem depois, na ordem de antes (os sem tradução, e os
	 * vínculos na ordem da conciliação). Devolve as transações traduzidas que vieram.
	 */
	private List<SourceTransaction> reconcileAccount(Connection connection, long accountId, AccountFetch fetch,
			Instant now, Tally tally) {
		Map<String, Fetched<SourceTransaction>> byExternalId = new HashMap<>();
		List<SourceTransaction> arrived = new ArrayList<>();
		List<SourceRecord> toRecord = new ArrayList<>();
		for (Fetched<SourceTransaction> fetched : fetch.transactions()) {
			if (fetched.translated() == null) {
				toRecord.add(record(connection, RecordKind.TRANSACTION, fetched, now));
			}
			else {
				byExternalId.put(fetched.externalId(), fetched);
				arrived.add(fetched.translated());
			}
		}
		arrived.sort(Comparator.comparing(SourceTransaction::date).thenComparing(SourceTransaction::externalId));
		ReconciliationPlan plan = Reconciliation.reconcile(linkedFacts.of(connection.id(), accountId), arrived,
				fetch.window().removalRange());
		List<Arrival> arrivals = new ArrayList<>();
		List<Revision> revisions = new ArrayList<>();
		List<Long> removals = new ArrayList<>();
		List<Link> links = new ArrayList<>();
		for (Outcome outcome : plan.outcomes()) {
			switch (outcome) {
				case Created created -> {
					SourceTransaction fact = created.fact();
					links.add(new Link(byExternalId.get(fact.externalId()), null, arrivals.size()));
					arrivals.add(new Arrival(factOf(fact), fact.suggestedNote()));
					tally.created++;
				}
				case Revised revised -> {
					revisions.add(new Revision(revised.entryId(), factOf(revised.fact())));
					links.add(new Link(byExternalId.get(revised.fact().externalId()), revised.entryId(), -1));
					tally.revised++;
				}
				case Unchanged unchanged -> links
					.add(new Link(byExternalId.get(unchanged.fact().externalId()), unchanged.entryId(), -1));
				case Removed removed -> {
					removals.add(removed.entryId());
					tally.removed++;
				}
			}
		}
		List<Transaction> created = facts.applyAll(accountId, arrivals, revisions, removals);
		for (Link link : links) {
			long entryId = link.entryId() != null ? link.entryId()
					: created.get(link.arrival()).facts().getFirst().id();
			toRecord.add(record(connection, RecordKind.TRANSACTION, Objects.requireNonNull(link.fetched()), now)
				.linkedTo(entryId));
		}
		records.saveAll(toRecord);
		tally.removedFromJoined.addAll(plan.removedFromJoined());
		return arrived;
	}

	/**
	 * O registro de uma transação que vai ligado a um lançamento: o já conhecido ({@code entryId}) ou o fato da
	 * chegada de índice {@code arrival}, que só tem id depois de gravado.
	 */
	private record Link(Fetched<SourceTransaction> fetched, Long entryId, int arrival) {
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
