package dev.financas.ledger.infra.transaction;

import static dev.financas.ledger.domain.transaction.ClassificationSource.MANUAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.Balance;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.balance.Coverage;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;

class JdbcTransactionRepositoryTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcTransactionRepository transactions;

	private Account suspense;

	private Account checking;

	private Account savings;

	private Account market;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.observedCopyIn(dir);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		transactions = new JdbcTransactionRepository(jdbc);
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));
		savings = accounts.save(Account.tracked("Poupança", AccountType.SAVINGS, null, null, 1));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
	}

	@Test
	void aTransactionGoesAndComesBackWithItsEntriesAndTheReportedCounterparty() {
		ReportedCounterparty counterparty = new ReportedCounterparty("Mercado Bom Preço", "12.345.678/0001-90",
				PersonType.COMPANY, new CounterpartyAccount("033", "0001", "12345-6"));
		Entry fact = Entry.fact(checking, new BigDecimal("-87.40"), DAY, EntryStatus.PENDING, Channel.DEBIT,
				"COMPRA CARTAO DEBITO", counterparty);
		Transaction pending = Transaction.pending(DAY, fact, suspense).withTitle("Mercado").withNote("semana")
			.withExtraordinary(true);

		Transaction saved = transactions.save(pending);

		assertThat(saved.id()).isNotNull();
		assertThat(saved.entries()).allSatisfy(entry -> assertThat(entry.id()).isNotNull());
		assertThat(transactions.findById(saved.id())).contains(saved);
		assertThat(saved).usingRecursiveComparison().ignoringFields("id", "entries.id", "events").isEqualTo(pending);
		assertThat(saved.facts().getFirst().account()).isEqualTo(checking.ref());
	}

	@Test
	void classifyingKeepsTheFactIdAndRecreatesTheCounter() {
		Transaction saved = save(checking, "-87.40", DAY);
		long factId = saved.facts().getFirst().id();
		long suspenseId = saved.counters().getFirst().id();

		Transaction classified = transactions.save(saved.classify(market, MANUAL));

		assertThat(classified.facts().getFirst().id()).isEqualTo(factId);
		assertThat(classified.counters()).singleElement().satisfies(counter -> {
			assertThat(counter.id()).isNotEqualTo(suspenseId);
			assertThat(counter.account().id()).isEqualTo(market.id());
		});
		assertThat(count("SELECT count(*) FROM entry WHERE id = " + suspenseId)).isZero();
	}

	@Test
	void joiningMovesTheOtherFactKeepingItsIdAndSeparatingMovesItBack() {
		Transaction out = save(checking, "-500.00", DAY);
		Transaction in = save(savings, "500.00", DAY.plusDays(1));
		long inFactId = in.facts().getFirst().id();

		Transaction joined = transactions.saveAll(List.of(out.join(in, MANUAL)), List.of(in.id())).getFirst();

		assertThat(joined.facts()).extracting(Entry::id).contains(inFactId);
		assertThat(transactions.findById(in.id())).isEmpty();

		List<Transaction> parts = transactions.saveAll(joined.separate(suspense), List.of());
		Transaction first = parts.get(0);
		Transaction second = parts.get(1);

		assertThat(second.facts()).extracting(Entry::id).containsExactly(inFactId);
		assertThat(first.facts()).extracting(Entry::id).containsExactly(out.facts().getFirst().id());
		assertThat(first.id()).isEqualTo(out.id());
	}

	@Test
	void savingManyTransactionsReadsEachThingOnceForTheWholeSave() {
		Transaction out = save(checking, "-500.00", DAY);
		Transaction in = save(savings, "500.00", DAY.plusDays(1));
		Transaction other = save(checking, "-87.40", DAY);
		Transaction another = save(checking, "-12.00", DAY);
		Transaction gone = save(savings, "30.00", DAY);
		transactions.delete(gone.id());

		List<Transaction> saved;
		WorkUnit unit = WorkUnit.open("saveAll");
		try {
			saved = transactions.saveAll(List.of(out.join(in, MANUAL), other.classify(market, MANUAL),
					another.classify(market, MANUAL), gone), List.of(in.id()));
		}
		finally {
			unit.close();
		}

		assertThat(RepeatedStatementSensor.findings(unit)).isEmpty();
		assertThat(unit.executions()).extracting(WorkUnit.Execution::sql)
			.noneMatch(sql -> sql.startsWith("SELECT count(*)"));
		assertThat(saved).extracting(Transaction::id).containsExactly(out.id(), other.id(), another.id(), gone.id());
		assertThat(saved.get(1).counters()).extracting(entry -> entry.account().id()).containsExactly(market.id());
		assertThat(transactions.findById(gone.id())).contains(saved.get(3));
		assertThat(transactions.findById(in.id())).isEmpty();
	}

	@Test
	void savingWithAnIdThatIsNotThereRecreatesTheTransactionAndItsEntriesWithTheSameIds() {
		Transaction saved = save(checking, "-87.40", DAY);
		transactions.delete(saved.id());

		Transaction restored = transactions.save(saved);

		assertThat(restored).isEqualTo(saved);
	}

	@Test
	void aFactNeverLeavesATransactionWithoutGoingToAnother() {
		Transaction out = save(checking, "-500.00", DAY);
		Transaction in = save(savings, "500.00", DAY);
		Transaction joined = transactions.saveAll(List.of(out.join(in, MANUAL)), List.of(in.id())).getFirst();
		Transaction onlyTheFirstPart = joined.separate(suspense).getFirst();

		assertThatThrownBy(() -> transactions.save(onlyTheFirstPart)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("fatos não se apagam");
	}

	@Test
	void aFactDoesNotComeFromATransactionOutsideTheSave() {
		Transaction out = save(checking, "-500.00", DAY);
		Transaction in = save(savings, "500.00", DAY);

		assertThatThrownBy(() -> transactions.save(out.join(in, MANUAL))).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("não faz parte desta gravação");
		assertThat(transactions.findById(in.id())).contains(in);
	}

	@Test
	void theOpeningBalanceIsMarkedForItsAccount() {
		Transaction opening = Transaction.pending(DAY,
				Entry.fact(checking, new BigDecimal("100.00"), DAY, EntryStatus.POSTED, null, "Saldo inicial", null),
				suspense);

		Transaction saved = transactions.saveOpeningBalance(checking.id(), opening);

		assertThat(transactions.findOpeningBalances(checking.id())).containsExactly(saved);
		assertThat(transactions.findOpeningBalances(savings.id())).isEmpty();
		transactions.delete(saved.id());
		assertThat(transactions.findOpeningBalances(checking.id())).isEmpty();
	}

	@Test
	void findsByPeriodOfTheOperationDateAndByAccount() {
		Transaction august = save(checking, "-10.00", LocalDate.of(2026, 8, 31));
		Transaction september = save(checking, "-20.00", LocalDate.of(2026, 9, 1));
		Transaction inSavings = save(savings, "30.00", LocalDate.of(2026, 8, 10));

		assertThat(transactions.findByPeriod(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), null))
			.containsExactly(inSavings, august);
		assertThat(transactions.findByPeriod(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 30), checking.id()))
			.containsExactly(august, september);
		assertThat(transactions.findByAccount(savings.id())).containsExactly(inSavings);
		assertThat(transactions.findAll()).containsExactly(inSavings, august, september);
	}

	@Test
	void theBatchesGoThroughEveryTransactionByIdAndThePendingOnesThroughThePending() {
		Transaction first = save(checking, "-10.00", LocalDate.of(2026, 9, 1));
		Transaction second = transactions.save(save(checking, "-20.00", LocalDate.of(2026, 8, 1)).classify(market, MANUAL));
		Transaction third = save(savings, "30.00", LocalDate.of(2026, 8, 10));

		assertThat(transactions.findBatch(Long.MIN_VALUE, 2)).containsExactly(first, second);
		assertThat(transactions.findBatch(second.id(), 2)).containsExactly(third);
		assertThat(transactions.findBatch(third.id(), 2)).isEmpty();
		assertThat(transactions.findPendingBatch(Long.MIN_VALUE, 1)).containsExactly(first);
		assertThat(transactions.findPendingBatch(first.id(), 5)).containsExactly(third);
		assertThat(transactions.findPendingBatch(third.id(), 5)).isEmpty();
	}

	@Test
	void theCandidatesOfARefundHaveAFactOfThatAmountInTheAccountUpToTheDay() {
		Transaction out = save(checking, "-87.40", LocalDate.of(2026, 8, 3));
		save(checking, "87.40", LocalDate.of(2026, 8, 4));
		save(checking, "-87.40", LocalDate.of(2026, 8, 6));
		save(savings, "-87.40", LocalDate.of(2026, 8, 3));
		save(checking, "-87.41", LocalDate.of(2026, 8, 3));
		Transaction earlier = save(checking, "-87.40", LocalDate.of(2026, 7, 30));

		assertThat(transactions.findByFact(checking.id(), new BigDecimal("-87.40"), LocalDate.of(2026, 8, 5)))
			.containsExactly(earlier, out);
	}

	@Test
	void manyRefundsLookForTheirCandidatesInOneQueryWithTheSameAnswerAsOneByOne() {
		Transaction out = save(checking, "-87.40", LocalDate.of(2026, 8, 3));
		save(checking, "87.40", LocalDate.of(2026, 8, 4));
		save(checking, "-87.40", LocalDate.of(2026, 8, 6));
		Transaction other = save(savings, "-87.40", LocalDate.of(2026, 8, 3));
		save(checking, "-12.00", LocalDate.of(2026, 8, 3));
		Transaction twelve = save(savings, "-12.00", LocalDate.of(2026, 8, 1));
		List<TransactionRepository.FactLookup> lookups = List.of(
				new TransactionRepository.FactLookup(checking.id(), new BigDecimal("-87.40"), LocalDate.of(2026, 8, 5)),
				new TransactionRepository.FactLookup(savings.id(), new BigDecimal("-12.00"), LocalDate.of(2026, 8, 2)),
				new TransactionRepository.FactLookup(savings.id(), new BigDecimal("-87.40"), LocalDate.of(2026, 8, 2)));

		List<Transaction> found;
		WorkUnit unit = WorkUnit.open("devoluções");
		try {
			found = transactions.findByFacts(lookups);
		}
		finally {
			unit.close();
		}

		assertThat(found).containsExactly(twelve, out);
		assertThat(found).containsExactlyInAnyOrderElementsOf(lookups.stream()
			.flatMap(lookup -> transactions.findByFact(lookup.accountId(), lookup.amount(), lookup.upTo()).stream())
			.toList());
		assertThat(unit.executions()).hasSize(1);
		assertThat(other.id()).isNotNull();
	}

	@Test
	void theOpeningBalancesAmongSomeTransactionsComeInOneQuery() {
		Transaction opening = save(checking, "100.00", DAY);
		Transaction plain = save(checking, "-10.00", DAY);
		transactions.markOpeningBalance(opening.id(), checking.id());

		assertThat(transactions.openingBalancesAmong(List.of(plain.id(), opening.id(), 999_999L)))
			.containsExactly(opening.id());
		assertThat(transactions.isOpeningBalance(plain.id())).isFalse();
		assertThatThrownBy(() -> transactions.requireNoneIsOpeningBalance(List.of(plain.id(), opening.id())))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void theBalanceInSqlMatchesTheDomainBalance() {
		save(checking, "1000.00", LocalDate.of(2026, 8, 1));
		save(checking, "-87.40", LocalDate.of(2026, 8, 5));
		save(checking, "-12.35", LocalDate.of(2026, 8, 5), EntryStatus.PENDING);
		save(checking, "-50.00", LocalDate.of(2026, 8, 6), EntryStatus.REMOVED);
		save(checking, "0.57", LocalDate.of(2026, 8, 31));
		Transaction out = save(checking, "-500.00", LocalDate.of(2026, 8, 10));
		Transaction in = save(savings, "500.00", LocalDate.of(2026, 8, 12));
		transactions.saveAll(List.of(out.join(in, MANUAL)), List.of(in.id()));
		List<Transaction> all = transactions.findByPeriod(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1), null);

		for (Account account : List.of(checking, savings, suspense, market)) {
			for (LocalDate day = LocalDate.of(2026, 7, 31); !day.isAfter(LocalDate.of(2026, 9, 1)); day = day.plusDays(1)) {
				for (BalanceMode mode : BalanceMode.values()) {
					assertThat(transactions.balance(account.id(), day, mode))
						.as("%s em %s (%s)", account.name(), day, mode)
						.isEqualTo(Balance.of(account.id(), all, day, mode));
				}
			}
		}
		assertThat(transactions.balance(checking.id(), LocalDate.of(2026, 8, 5), BalanceMode.POSTED))
			.isEqualTo(new BigDecimal("912.60"));
	}

	@Test
	void knowsWhetherAnAccountHasEntriesAndAfterADate() {
		save(checking, "-87.40", DAY);
		save(checking, "-10.00", DAY.plusDays(3), EntryStatus.REMOVED);

		assertThat(transactions.hasEntries(checking.id())).isTrue();
		assertThat(transactions.hasEntries(market.id())).isFalse();
		assertThat(transactions.hasEntriesAfter(checking.id(), DAY.minusDays(1))).isTrue();
		assertThat(transactions.hasEntriesAfter(checking.id(), DAY)).isFalse();
	}

	@Test
	void theBalancesTheFirstAndTheLastDayAreTheJavaCountOverTheAccount() {
		save(checking, "0.10", DAY.minusDays(5), EntryStatus.REMOVED);
		save(checking, "0.20", DAY.minusDays(3));
		save(checking, "-0.30", DAY);
		save(checking, "1234567.89", DAY.plusDays(2), EntryStatus.PENDING);
		save(checking, "-0.07", DAY.plusDays(4));
		save(savings, "999.99", DAY.minusDays(9));
		List<Transaction> all = transactions.findAll();
		List<LocalDate> days = List.of(DAY.minusDays(10), DAY.minusDays(3), DAY, DAY.plusDays(2), DAY.plusDays(30));

		for (BalanceMode mode : BalanceMode.values()) {
			assertThat(transactions.balances(checking.id(), days, mode)).hasSize(days.size())
				.allSatisfy((day, balance) -> assertThat(balance)
					.isEqualTo(Balance.of(checking.id(), all, day, mode)));
			assertThat(transactions.balance(checking.id(), DAY, mode))
				.isEqualTo(Balance.of(checking.id(), all, DAY, mode));
		}
		assertThat(transactions.balances(checking.id(), List.of(), BalanceMode.POSTED)).isEmpty();
		assertThat(transactions.firstPostedOn(checking.id())).contains(Coverage.startOfData(checking.id(), all));
		assertThat(transactions.firstPostedOn(market.id())).isEmpty();
		assertThat(transactions.lastPostedOn(checking.id(), DAY.plusDays(3))).contains(DAY.plusDays(2));
		assertThat(transactions.lastPostedOn(checking.id(), DAY.minusDays(4))).contains(DAY.minusDays(5));
		assertThat(transactions.lastPostedOn(checking.id(), DAY.minusDays(6))).isEmpty();
	}

	@Test
	void manyAccountsHaveTheSameBalancesAndDaysAsOneByOne() {
		save(checking, "0.10", DAY.minusDays(5), EntryStatus.REMOVED);
		save(checking, "0.20", DAY.minusDays(3));
		save(checking, "1234567.89", DAY.plusDays(2), EntryStatus.PENDING);
		save(savings, "999.99", DAY.minusDays(9));
		List<LocalDate> days = List.of(DAY.minusDays(10), DAY.minusDays(3), DAY.plusDays(2));
		List<Long> ids = List.of(checking.id(), savings.id(), market.id());

		for (BalanceMode mode : BalanceMode.values()) {
			Map<Long, Map<LocalDate, BigDecimal>> many = transactions.balancesOf(
					Map.of(checking.id(), days, savings.id(), List.of(DAY), market.id(), List.of()), mode);
			assertThat(many).containsOnlyKeys(checking.id(), savings.id());
			assertThat(many.get(checking.id())).isEqualTo(transactions.balances(checking.id(), days, mode));
			assertThat(many.get(savings.id())).isEqualTo(transactions.balances(savings.id(), List.of(DAY), mode));
		}
		assertThat(transactions.firstPostedOnOf(ids)).containsExactlyInAnyOrderEntriesOf(
				Map.of(checking.id(), transactions.firstPostedOn(checking.id()).orElseThrow(), savings.id(),
						DAY.minusDays(9)));
		assertThat(transactions.lastPostedOnOf(ids, DAY)).containsExactlyInAnyOrderEntriesOf(
				Map.of(checking.id(), DAY.minusDays(3), savings.id(), DAY.minusDays(9)));
		assertThat(transactions.accountsWithEntries(ids)).containsExactlyInAnyOrder(checking.id(), savings.id());
	}

	private Transaction save(Account account, String amount, LocalDate day) {
		return save(account, amount, day, EntryStatus.POSTED);
	}

	private Transaction save(Account account, String amount, LocalDate day, EntryStatus status) {
		Entry fact = Entry.fact(account, new BigDecimal(amount), day, status, Channel.PIX, "PIX", null);
		return transactions.save(Transaction.pending(day, fact, suspense));
	}

	private int count(String sql) {
		return jdbc.sql(sql).query(Integer.class).single();
	}
}
