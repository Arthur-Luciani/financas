package dev.financas.ledger.domain;

import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.Balance;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Invariantes do Livro (ADR-0015, item 3) sobre sequências aleatórias de criar, classificar,
 * dividir, juntar, separar e revisar fato. O domínio pode recusar uma operação (exceção de
 * domínio), mas nunca deixa uma transação desequilibrada nem perde ou duplica um fato.
 */
class LedgerPropertyTest {

	private static final LocalDate START = LocalDate.of(2026, 8, 1);

	private static final LocalDate FAR = LocalDate.of(2099, 12, 31);

	private static final List<Account> TRACKED = List.of(Contas.umaCorrente(), Contas.umaPoupanca(), Contas.umCartao());

	private static final List<Account> CONTRAS = Stream
		.concat(Stream.of(Contas.umaCategoria("Mercado"), Contas.umaCategoria("Limpeza"),
				Contas.umaCategoriaDeReceita("Receitas"), Contas.propriasNaoAcompanhadas(), Contas.saldoInicial()),
				TRACKED.stream())
		.toList();

	private static final Map<Long, Account> BY_ID = new HashMap<>();

	static {
		Stream.concat(TRACKED.stream(), CONTRAS.stream()).forEach(account -> BY_ID.put(account.id(), account));
	}

	sealed interface Op permits Create, Mirror, Classify, Split, Join, Separate, Revise, Unclassify {

		/** A mesma operação, com tudo efetivado. */
		default Op posted() {
			return this;
		}
	}

	record Create(int account, long cents, EntryStatus status, int day) implements Op {
		@Override
		public Op posted() {
			return new Create(account, cents, EntryStatus.POSTED, day);
		}
	}

	/** Cria o outro lado de uma transação pendente (a transferência, o estorno): o que dá para juntar. */
	record Mirror(int tx, int account, int day) implements Op {
	}

	record Classify(int tx, int contra, ClassificationSource source) implements Op {
	}

	record Split(int tx, int contra1, int contra2, int percent) implements Op {
	}

	record Join(int tx) implements Op {
	}

	record Separate(int tx) implements Op {
	}

	/** O app desfaz a própria classificação (a regra perdeu o motivo). */
	record Unclassify(int tx) implements Op {
	}

	record Revise(int tx, int fact, long cents, EntryStatus status, int day) implements Op {
		@Override
		public Op posted() {
			return new Revise(tx, fact, cents, EntryStatus.POSTED, day);
		}
	}

	@Provide
	Arbitrary<List<Op>> operations() {
		Arbitrary<Integer> index = Arbitraries.integers().between(0, 99);
		Arbitrary<Long> cents = Arbitraries.longs().between(-500_000, 500_000).filter(c -> c != 0);
		Arbitrary<EntryStatus> status = Arbitraries.of(EntryStatus.class);
		Arbitrary<Integer> day = Arbitraries.integers().between(0, 30);
		Arbitrary<Op> op = Arbitraries.frequencyOf(
				Tuple.of(4, Combinators.combine(index, cents, status, day).as(Create::new)),
				Tuple.of(3, Combinators.combine(index, index, day).as(Mirror::new)),
				Tuple.of(3,
						Combinators.combine(index, index, Arbitraries.of(ClassificationSource.class)).as(Classify::new)),
				Tuple.of(2, Combinators
					.combine(index, index, index, Arbitraries.integers().between(1, 99))
					.as(Split::new)),
				Tuple.of(3, index.map(Join::new)),
				Tuple.of(2, index.map(Separate::new)),
				Tuple.of(2, index.map(Unclassify::new)),
				Tuple.of(3, Combinators.combine(index, index, cents, status, day).as(Revise::new)));
		return op.list().ofMinSize(1).ofMaxSize(40);
	}

	@Provide
	Arbitrary<List<Op>> postedOperations() {
		return operations().map(ops -> ops.stream().map(Op::posted).toList());
	}

	@Property
	void everyTransactionSumsToZeroAndNoFactIsLostOrDuplicated(@ForAll("operations") List<Op> ops) {
		List<Long> created = new ArrayList<>();
		List<Transaction> pool = new ArrayList<>();
		for (Op op : ops) {
			Outcome outcome = apply(pool, op, created);
			Statistics.label("operação").collect(op.getClass().getSimpleName(), outcome);

			for (Transaction tx : pool) {
				assertBalanced(tx);
			}
			List<Long> factIds = pool.stream().flatMap(tx -> tx.facts().stream()).map(Entry::id).toList();
			assertThat(factIds).containsExactlyInAnyOrderElementsOf(created);
		}
		Statistics.label("operação").coverage(coverage -> {
			for (String name : List.of("Create", "Mirror", "Classify", "Split", "Join", "Separate", "Revise")) {
				coverage.check(name, Outcome.DONE).count(count -> count > 0);
			}
		});
	}

	@Property
	void balanceIsTheSumOfTheEntriesOfTheAccount(@ForAll("operations") List<Op> ops,
			@ForAll("days") LocalDate date) {
		List<Transaction> pool = new ArrayList<>();
		applyAll(pool, ops);

		for (Account account : BY_ID.values()) {
			for (BalanceMode mode : BalanceMode.values()) {
				BigDecimal expected = pool.stream()
					.flatMap(tx -> tx.entries().stream())
					.filter(entry -> entry.account().id() == account.id())
					.filter(entry -> !entry.postedOn().isAfter(date))
					.filter(entry -> entry.status() == EntryStatus.POSTED
							|| (mode == BalanceMode.WITH_PENDING && entry.status() == EntryStatus.PENDING))
					.map(Entry::amount)
					.reduce(Money.ZERO, BigDecimal::add);
				assertThat(Balance.of(account.id(), pool, date, mode)).isEqualTo(expected);
			}
		}
	}

	@Property
	void balancesOfAllAccountsSumToZero(@ForAll("postedOperations") List<Op> ops) {
		List<Transaction> pool = new ArrayList<>();
		applyAll(pool, ops);

		BigDecimal total = Stream.concat(BY_ID.values().stream(), Stream.of(A_CLASSIFICAR))
			.map(account -> Balance.of(account.id(), pool, FAR, BalanceMode.POSTED))
			.reduce(Money.ZERO, BigDecimal::add);
		assertThat(total).isEqualTo(Money.ZERO);
	}

	@Property
	void separatingAJoinGivesBackTheSameFacts(@ForAll("pairs") List<Transaction> pair) {
		Transaction a = pair.get(0);
		Transaction b = pair.get(1);

		List<Transaction> parts = a.join(b, ClassificationSource.AUTO).separate(A_CLASSIFICAR);

		List<Entry> facts = parts.stream().flatMap(part -> part.facts().stream()).toList();
		assertThat(facts).containsExactlyInAnyOrderElementsOf(Stream.concat(a.facts().stream(), b.facts().stream()).toList());
		assertThat(parts).allMatch(Transaction::isPending);
		parts.forEach(LedgerPropertyTest::assertBalanced);
	}

	@Provide
	Arbitrary<LocalDate> days() {
		return Arbitraries.integers().between(-1, 40).map(START::plusDays);
	}

	@Provide
	Arbitrary<List<Transaction>> pairs() {
		Arbitrary<Long> cents = Arbitraries.longs().between(-500_000, 500_000).filter(c -> c != 0);
		Arbitrary<Account> account = Arbitraries.of(TRACKED);
		Arbitrary<EntryStatus> status = Arbitraries.of(EntryStatus.class);
		Arbitrary<Integer> day = Arbitraries.integers().between(0, 30);
		return Combinators.combine(cents, account, account, status, status, day, day)
			.as((c, accountA, accountB, statusA, statusB, dayA, dayB) -> List.of(
					pending(accountA, BigDecimal.valueOf(c, 2), statusA, dayA),
					pending(accountB, BigDecimal.valueOf(-c, 2), statusB, dayB)));
	}

	private static Transaction pending(Account account, BigDecimal amount, EntryStatus status, int day) {
		return Transacoes.umaPendente(Transacoes.umFato(account, amount.toPlainString(), START.plusDays(day), status));
	}

	enum Outcome {
		/** O domínio aceitou. */
		DONE,
		/** O domínio recusou, com razão (classificar na conta do próprio fato, parte zero…). */
		REFUSED,
		/** Não havia sobre o que operar (conjunto vazio, nada para juntar ou separar). */
		SKIPPED
	}

	/** Aplica as operações em ordem; se cada uma passou ou foi recusada não importa para os saldos. */
	private static void applyAll(List<Transaction> pool, List<Op> ops) {
		for (Op op : ops) {
			var _ = apply(pool, op, new ArrayList<>());
		}
	}

	/**
	 * Aplica a operação ao conjunto. Só classificar e dividir podem ser recusados: criar, revisar
	 * fato (a fonte manda), juntar com um par que se anula e separar uma junção nunca falham; se
	 * falharem, a exceção derruba a propriedade.
	 */
	private static Outcome apply(List<Transaction> pool, Op op, List<Long> created) {
		if (pool.isEmpty() && !(op instanceof Create)) {
			return Outcome.SKIPPED;
		}
		switch (op) {
			case Create c -> {
				Transaction tx = pending(TRACKED.get(c.account() % TRACKED.size()), BigDecimal.valueOf(c.cents(), 2),
						c.status(), c.day());
				pool.add(tx);
				created.add(tx.facts().getFirst().id());
			}
			case Mirror m -> {
				BigDecimal kept = keptSum(pool.get(m.tx() % pool.size()));
				if (kept.signum() == 0) {
					return Outcome.SKIPPED;
				}
				Transaction tx = pending(TRACKED.get(m.account() % TRACKED.size()), kept.negate(), EntryStatus.POSTED,
						m.day());
				pool.add(tx);
				created.add(tx.facts().getFirst().id());
			}
			case Classify c -> {
				int i = c.tx() % pool.size();
				try {
					pool.set(i, pool.get(i).classify(CONTRAS.get(c.contra() % CONTRAS.size()), c.source()));
				}
				catch (IllegalArgumentException | IllegalStateException refused) {
					return Outcome.REFUSED;
				}
			}
			case Split s -> {
				int i = s.tx() % pool.size();
				Transaction tx = pool.get(i);
				BigDecimal total = tx.factsTotal().negate();
				BigDecimal first = total.multiply(BigDecimal.valueOf(s.percent()))
					.divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
				try {
					pool.set(i, tx.split(List.of(new Allocation(CONTRAS.get(s.contra1() % CONTRAS.size()), first),
							new Allocation(CONTRAS.get(s.contra2() % CONTRAS.size()), total.subtract(first))),
							ClassificationSource.MANUAL));
				}
				catch (IllegalArgumentException | IllegalStateException refused) {
					return Outcome.REFUSED;
				}
			}
			case Join j -> {
				int i = j.tx() % pool.size();
				Transaction a = pool.get(i);
				int partner = -1;
				for (int k = 0; k < pool.size() && partner < 0; k++) {
					if (k != i && keptSum(a).add(keptSum(pool.get(k))).signum() == 0) {
						partner = k;
					}
				}
				if (partner < 0) {
					return Outcome.SKIPPED;
				}
				try {
					pool.set(i, a.join(pool.get(partner), ClassificationSource.AUTO));
				}
				catch (IllegalArgumentException refused) {
					// um fato e uma contrapartida do mesmo movimento: o que sobra pode não fechar
					return Outcome.REFUSED;
				}
				pool.remove(partner);
			}
			case Separate s -> {
				int i = s.tx() % pool.size();
				if (pool.get(i).facts().size() < 2) {
					return Outcome.SKIPPED;
				}
				List<Transaction> parts = pool.get(i).separate(A_CLASSIFICAR);
				pool.remove(i);
				pool.addAll(i, parts);
			}
			case Unclassify u -> {
				int i = u.tx() % pool.size();
				try {
					pool.set(i, pool.get(i).unclassify(A_CLASSIFICAR));
				}
				catch (IllegalStateException refused) {
					return Outcome.REFUSED;
				}
			}
			case Revise r -> {
				int i = r.tx() % pool.size();
				Transaction tx = pool.get(i);
				Entry fact = tx.facts().get(r.fact() % tx.facts().size());
				Entry revised = Entry.fact(BY_ID.get(fact.account().id()), BigDecimal.valueOf(r.cents(), 2),
						START.plusDays(r.day()), r.status(), Channel.PIX, "REVISADO", null);
				pool.set(i, tx.reviseFact(fact.id(), revised, A_CLASSIFICAR));
			}
		}
		return Outcome.DONE;
	}

	/** O que sobra da transação numa junção: tudo menos "A classificar". */
	private static BigDecimal keptSum(Transaction tx) {
		boolean byTheApp = tx.source() == ClassificationSource.RULE || tx.source() == ClassificationSource.AUTO;
		return sum(tx.entries()
			.stream()
			.filter(entry -> entry.isFact() || (!byTheApp && !entry.account().isSystem(SystemAccount.SUSPENSE)))
			.toList());
	}

	private static BigDecimal sum(Collection<Entry> entries) {
		return entries.stream().map(Entry::amount).reduce(Money.ZERO, BigDecimal::add);
	}

	private static void assertBalanced(Transaction tx) {
		assertThat(sum(tx.entries())).isEqualTo(Money.ZERO);
		assertThat(tx.entries()).hasSizeGreaterThanOrEqualTo(2);
		assertThat(tx.facts()).isNotEmpty();
		EntryStatus counterStatus = EntryStatus.ofCounters(tx.facts().stream().map(Entry::status).toList());
		assertThat(tx.counters()).allMatch(counter -> counter.status() == counterStatus);
		Set<Long> ids = new HashSet<>();
		assertThat(tx.entries().stream().map(Entry::id).filter(id -> id != null)).allMatch(ids::add);
	}
}
