package dev.financas.sources.domain.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;

import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.sources.domain.reconciliation.Outcome.Created;
import dev.financas.sources.domain.reconciliation.Outcome.Removed;
import dev.financas.sources.domain.reconciliation.Outcome.Revised;
import dev.financas.sources.domain.reconciliation.Outcome.Unchanged;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * Invariantes da conciliação (ADR-0015, item 3) sobre sequências de retratos da fonte: transações
 * que aparecem, mudam de status e de valor, voltam com outro id (com e sem o {@code providerId}) e
 * somem. O Livro é simulado pelos vínculos que a conciliação conhece.
 */
class ReconciliationPropertyTest {

	private static final Account CORRENTE = Contas.umaCorrente();

	private static final LocalDate START = LocalDate.of(2026, 8, 1);

	private static final DateRange WINDOW = new DateRange(START.plusDays(2), LocalDate.MAX);

	/** Uma transação do retrato, gerada sobre um "movimento" de 0 a 7 (o mesmo dinheiro). */
	record Seen(int movement, int version, boolean pending, int extraCents, int dayShift, boolean withProvider) {

		SourceTransaction toSource() {
			BigDecimal amount = BigDecimal.valueOf(-(1_000 + movement * 731L + extraCents), 2);
			String providerId = withProvider ? "p" + movement : null;
			return new SourceTransaction("t" + movement + "-" + version, providerId, "conta-1", amount,
					START.plusDays(movement + dayShift), pending ? EntryStatus.PENDING : EntryStatus.POSTED,
					Channel.PIX, "PIX " + movement, null, null);
		}
	}

	@Provide
	Arbitrary<List<List<SourceTransaction>>> snapshots() {
		Arbitrary<Seen> seen = Combinators.combine(Arbitraries.integers().between(0, 7),
				Arbitraries.integers().between(0, 1), Arbitraries.of(true, false), Arbitraries.integers().between(0, 60),
				Arbitraries.integers().between(0, 3), Arbitraries.of(true, false))
			.as(Seen::new);
		Arbitrary<List<SourceTransaction>> snapshot = seen.list()
			.ofMaxSize(8)
			.uniqueElements(tx -> tx.movement())
			.map(list -> list.stream().map(Seen::toSource).toList());
		return snapshot.list().ofMinSize(1).ofMaxSize(10);
	}

	@Property(tries = 500)
	void reconcilingTheSameSnapshotTwiceChangesNothing(@ForAll("snapshots") List<List<SourceTransaction>> sequence) {
		Ledger once = new Ledger();
		Ledger twice = new Ledger();
		for (List<SourceTransaction> snapshot : sequence) {
			once.receive(snapshot);
			twice.receive(snapshot);
			ReconciliationPlan again = twice.apply(snapshot);
			assertThat(again.outcomes()).as("o mesmo retrato outra vez").allMatch(Unchanged.class::isInstance);
		}
		assertThat(twice.facts).isEqualTo(once.facts);
		Statistics.collect(once.createdOrRevised > 0 ? "mudou" : "nada");
	}

	@Property(tries = 500)
	void noFactDisappearsAndEveryArrivedTransactionIsLinked(
			@ForAll("snapshots") List<List<SourceTransaction>> sequence) {
		Ledger ledger = new Ledger();
		int count = 0;
		for (List<SourceTransaction> snapshot : sequence) {
			ledger.receive(snapshot);
			assertThat(ledger.facts.size()).as("um fato nunca some").isGreaterThanOrEqualTo(count);
			count = ledger.facts.size();
			for (SourceTransaction tx : snapshot) {
				assertThat(ledger.facts.values()).as("vínculo de %s", tx.externalId())
					.anySatisfy(fact -> assertThat(fact.externalIds()).contains(tx.externalId()));
			}
			Set<String> claimed = new HashSet<>();
			for (LinkedFact fact : ledger.facts.values()) {
				fact.externalIds().forEach(id -> assertThat(claimed.add(id)).as("id %s em dois fatos", id).isTrue());
			}
		}
	}

	/** O Livro simulado: os fatos vinculados, aplicando o plano como a sincronização aplica. */
	static final class Ledger {

		final Map<Long, LinkedFact> facts = new LinkedHashMap<>();

		private long nextId = 1;

		int createdOrRevised;

		/** Aplica o retrato quando o plano não importa ao teste. */
		void receive(List<SourceTransaction> snapshot) {
			var _ = apply(snapshot);
		}

		ReconciliationPlan apply(List<SourceTransaction> snapshot) {
			ReconciliationPlan plan = Reconciliation.reconcile(List.copyOf(facts.values()), snapshot, WINDOW);
			for (Outcome outcome : plan.outcomes()) {
				switch (outcome) {
					case Created created -> {
						long id = nextId++;
						facts.put(id, link(new LinkedFact(entry(id, created.fact()), Set.of(), Set.of(), false),
								created.fact()));
						createdOrRevised++;
					}
					case Revised revised -> {
						LinkedFact old = facts.get(revised.entryId());
						facts.put(revised.entryId(), link(new LinkedFact(entry(revised.entryId(), revised.fact()),
								old.externalIds(), old.providerIds(), false), revised.fact()));
						createdOrRevised++;
					}
					case Unchanged unchanged -> facts.put(unchanged.entryId(),
							link(facts.get(unchanged.entryId()), unchanged.fact()));
					case Removed removed -> {
						LinkedFact old = facts.get(removed.entryId());
						Entry e = old.entry();
						facts.put(removed.entryId(), new LinkedFact(new Entry(e.id(), e.account(), e.amount(),
								e.postedOn(), EntryStatus.REMOVED, e.role(), e.channel(), e.description(),
								e.counterparty()), old.externalIds(), old.providerIds(), false));
					}
				}
			}
			return plan;
		}

		private static Entry entry(long id, SourceTransaction tx) {
			return Entry.fact(CORRENTE, tx.amount(), tx.date(), tx.status(), tx.channel(), tx.description(),
					tx.counterparty()).withId(id);
		}

		private static LinkedFact link(LinkedFact fact, SourceTransaction tx) {
			Set<String> externalIds = new HashSet<>(fact.externalIds());
			externalIds.add(tx.externalId());
			Set<String> providerIds = new HashSet<>(fact.providerIds());
			if (tx.providerId() != null) {
				providerIds.add(tx.providerId());
			}
			return new LinkedFact(fact.entry(), externalIds, providerIds, fact.joined());
		}
	}
}
