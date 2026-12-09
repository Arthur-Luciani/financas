package dev.financas.ledger.application.transaction;

import static dev.financas.ledger.domain.transaction.ClassificationSource.MANUAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.history.application.ChangeHistory;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.ChangeSetClosing;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.OpenChangeSet;
import dev.financas.history.domain.Raises;
import dev.financas.history.infra.SpringTransactionReads;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * O repositório que anota (ADR-0016, #565): o primeiro antes de cada transação na alteração vem do banco, numa leitura
 * só; nas gravações seguintes da mesma transação na mesma alteração, o antes vem da alteração aberta, sem reler. As
 * gravações rodam numa transação do banco com a peça do ADR-0053, como no app: a conferência do {@code saveAll} usa o
 * que o antes já leu.
 */
class RecordingTransactionRepositoryTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	private static final String LOAD = "SELECT t.id AS tx_id";

	@TempDir
	Path dir;

	private final List<OpenChangeSet> saved = new ArrayList<>();

	private JdbcTransactionRepository jdbcTransactions;

	private ChangeRecorder recorder;

	private RecordingTransactionRepository transactions;

	private TransactionTemplate inTransaction;

	private Account suspense;

	private Account checking;

	private Account market;

	private Account leisure;

	@BeforeEach
	void setUp() {
		DataSource dataSource = TestDatabase.observedDataSourceIn(dir);
		JdbcClient jdbc = JdbcClient.create(dataSource);
		inTransaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		jdbcTransactions = new JdbcTransactionRepository(jdbc, new SpringTransactionReads());
		ChangeHistory history = (ChangeHistory) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { ChangeHistory.class }, (proxy, method, args) -> {
					if (method.getName().equals("save")) {
						saved.add((OpenChangeSet) args[1]);
						return (long) saved.size();
					}
					throw new UnsupportedOperationException(method.getName());
				});
		recorder = new ChangeRecorder(history, Clock.fixed(Instant.parse("2026-08-05T12:00:00Z"), ZoneOffset.UTC),
				new StaticListableBeanFactory().getBeanProvider(ChangeSetClosing.class));
		transactions = new RecordingTransactionRepository(jdbcTransactions, recorder, new DomainEventPublisher() {
			@Override
			public void publish(DomainEvent event) {
			}

			@Override
			public void publishAll(Raises entity, long aggregateId) {
			}
		});
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		leisure = accounts.save(Account.category("Lazer", AccountClass.EXPENSE, 1));
	}

	@Test
	void theSecondSaveOfTheSameTransactionInAChangeSetDoesNotReadTheBeforeAgain() {
		Entry fact = Entry.fact(checking, new BigDecimal("-87.40"), DAY, EntryStatus.POSTED, Channel.PIX, "PIX", null);
		Transaction pending = jdbcTransactions.save(Transaction.pending(DAY, fact, suspense));

		List<String> secondSave = new ArrayList<>();
		inTransaction.executeWithoutResult(status -> recorder.within(ChangeCause.TRANSACTION, () -> {
			Transaction first = transactions.save(pending.classify(market, MANUAL));
			WorkUnit unit = WorkUnit.open("segunda gravação");
			try {
				transactions.save(first.classify(leisure, MANUAL));
			}
			finally {
				unit.close();
			}
			unit.executions().stream().map(WorkUnit.Execution::sql).forEach(secondSave::add);
		}));

		// a única leitura das transações na segunda gravação é a releitura do que foi gravado, dentro do delegate
		assertThat(secondSave).filteredOn(sql -> sql.startsWith(LOAD)).hasSize(1);
		assertThat(saved).singleElement()
			.extracting(OpenChangeSet::changes)
			.asInstanceOf(list(AggregateChange.class))
			.singleElement()
			.satisfies(change -> {
				assertThat(change.before()).isEqualTo(pending);
				assertThat(change.after()).isEqualTo(jdbcTransactions.findById(pending.id()).orElseThrow());
			});
	}

	@Test
	void theFirstBeforeOfEveryTransactionComesFromTheDatabaseInOneRead() {
		Transaction one = jdbcTransactions.save(Transaction.pending(DAY,
				Entry.fact(checking, new BigDecimal("-10.00"), DAY, EntryStatus.POSTED, Channel.PIX, "PIX", null),
				suspense));
		Transaction two = jdbcTransactions.save(Transaction.pending(DAY,
				Entry.fact(checking, new BigDecimal("-20.00"), DAY, EntryStatus.POSTED, Channel.PIX, "PIX", null),
				suspense));

		List<String> save = new ArrayList<>();
		inTransaction.executeWithoutResult(status -> recorder.within(ChangeCause.TRANSACTION, () -> {
			WorkUnit unit = WorkUnit.open("gravação");
			try {
				transactions.saveAll(List.of(one.classify(market, MANUAL), two.classify(market, MANUAL)), List.of());
			}
			finally {
				unit.close();
			}
			unit.executions().stream().map(WorkUnit.Execution::sql).forEach(save::add);
		}));

		// o antes das duas numa leitura, e o depois na releitura do delegate
		assertThat(save).filteredOn(sql -> sql.startsWith(LOAD)).hasSize(2);
		assertThat(saved.getFirst().changes()).extracting(AggregateChange::before).containsExactly(one, two);
	}
}
