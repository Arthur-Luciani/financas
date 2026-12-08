package dev.financas.ledger.infra.transaction;

import static dev.financas.ledger.domain.transaction.ClassificationSource.MANUAL;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.WorkUnit;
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

/**
 * As transações pela peça da transação do banco (ADR-0053, #565 etapa 6): uma gravação esquece as transações que ela
 * toca e as consultas, e a transação que ela não toca continua a lida; as gravadas e as apagadas são relidas do banco
 * numa consulta só.
 */
class TransactionReadsInTransactionTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	private static final String LOAD = "SELECT t.id AS tx_id";

	@TempDir
	Path dir;

	private TransactionTemplate inTransaction;

	private JdbcTransactionRepository transactions;

	private Account suspense;

	private Account checking;

	private Account market;

	@BeforeEach
	void setUp() {
		DataSource dataSource = TestDatabase.observedDataSourceIn(dir);
		JdbcClient jdbc = JdbcClient.create(dataSource);
		inTransaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		transactions = new JdbcTransactionRepository(jdbc, new SpringTransactionReads());
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
	}

	@Test
	void aSaveForgetsOnlyWhatItTouchesAndRereadsTheSavedAndTheDeletedInOneQuery() {
		Transaction kept = save("-10.00");
		Transaction changed = save("-20.00");
		Transaction gone = save("-30.00");

		List<String> sql = inTransaction.execute(status -> {
			transactions.findByIds(List.of(kept.id(), changed.id(), gone.id()));
			WorkUnit unit = WorkUnit.open("gravação");
			try {
				Transaction saved = transactions.saveAll(List.of(changed.classify(market, MANUAL)), List.of(gone.id()))
					.getFirst();
				assertThat(transactions.findById(kept.id())).contains(kept);
				assertThat(transactions.findById(gone.id())).isEmpty();
				assertThat(transactions.findById(changed.id())).contains(saved);
			}
			finally {
				unit.close();
			}
			return unit.executions().stream().map(WorkUnit.Execution::sql).toList();
		});

		// a releitura do que foi gravado e apagado, e nada mais: a que não mudou não volta ao banco
		assertThat(sql).filteredOn(statement -> statement.startsWith(LOAD)).hasSize(1);
	}

	@Test
	void onlyTheLastLotIsKeptSoWhoWalksTheWholeLedgerDoesNotHoldIt() {
		Transaction first = save("-10.00");
		Transaction second = save("-20.00");

		List<String> sql = inTransaction.execute(status -> {
			WorkUnit unit = WorkUnit.open("lotes");
			try {
				transactions.findBatch(Long.MIN_VALUE, 1);
				// o lote de agora fica para a leitura pelo id (o "antes" do histórico)
				assertThat(transactions.findById(first.id())).contains(first);
				transactions.findBatch(first.id(), 1);
				assertThat(transactions.findById(second.id())).contains(second);
				// o lote seguinte esqueceu o anterior: a transação dele volta ao banco
				assertThat(transactions.findById(first.id())).contains(first);
				transactions.findAll();
			}
			finally {
				unit.close();
			}
			return unit.executions().stream().map(WorkUnit.Execution::sql).toList();
		});

		// os dois lotes, a releitura da que o lote seguinte esqueceu e o livro inteiro
		assertThat(sql).filteredOn(statement -> statement.startsWith(LOAD)).hasSize(4);
	}

	private Transaction save(String amount) {
		Entry fact = Entry.fact(checking, new BigDecimal(amount), DAY, EntryStatus.POSTED, Channel.PIX, "PIX", null);
		return transactions.save(Transaction.pending(DAY, fact, suspense));
	}

}
