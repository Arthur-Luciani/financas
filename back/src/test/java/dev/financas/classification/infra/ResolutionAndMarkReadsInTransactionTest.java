package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.domain.classifier.NameSource;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.infra.resolution.JdbcResolutionRepository;
import dev.financas.classification.infra.review.JdbcReviewMarkRepository;
import dev.financas.history.infra.SpringTransactionReads;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * A resolução e a marca da revisão pela peça da transação do banco (ADR-0053, #565 etapa 8): na mesma transação, a de
 * uma transação já lida não volta ao banco, e a gravação do tipo a esquece; do lote, só o último fica (o das marcas vai
 * sempre ao banco). A resolução some em cascata com a
 * transação apagada, e o repositório das transações a esquece junto.
 */
class ResolutionAndMarkReadsInTransactionTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	@TempDir
	Path dir;

	private TransactionTemplate inTransaction;

	private JdbcTransactionRepository transactions;

	private JdbcResolutionRepository resolutions;

	private JdbcReviewMarkRepository marks;

	private Account suspense;

	private Account checking;

	@BeforeEach
	void setUp() {
		DataSource dataSource = TestDatabase.observedDataSourceIn(dir);
		JdbcClient jdbc = JdbcClient.create(dataSource);
		inTransaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		SpringTransactionReads reads = new SpringTransactionReads();
		transactions = new JdbcTransactionRepository(jdbc, reads);
		resolutions = new JdbcResolutionRepository(jdbc, reads);
		marks = new JdbcReviewMarkRepository(jdbc, reads);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));
	}

	/** O SQL que {@code work} mandou ao banco, dentro de uma transação já aberta. */
	private static List<String> sqlOf(Consumer<Void> work) {
		WorkUnit unit = WorkUnit.open("leituras");
		try {
			work.accept(null);
		}
		finally {
			unit.close();
		}
		return unit.executions().stream().map(WorkUnit.Execution::sql).toList();
	}

	@Test
	void aResolutionReadIsNotReadAgainUntilItIsSaved() {
		long tx = save("-10.00").id();
		long other = save("-20.00").id();
		Resolution first = new Resolution(null, null, null, "PIX", NameSource.REPORTED, null, null, null, null);
		resolutions.save(tx, first);

		inTransaction.executeWithoutResult(status -> {
			assertThat(resolutions.find(tx)).contains(first);
			assertThat(resolutions.find(other)).isEmpty();
			assertThat(sqlOf(nothing -> {
				assertThat(resolutions.find(tx)).contains(first);
				assertThat(resolutions.find(other)).as("a sem resolução fica sabida como não achada").isEmpty();
			})).isEmpty();
			assertThat(sqlOf(nothing -> assertThat(resolutions.findByTransactions(List.of(tx, other))).containsOnlyKeys(tx)))
				.as("o lote sai do que já se leu")
				.isEmpty();

			Resolution second = new Resolution(null, null, null, "Mercado", NameSource.MANUAL, null, null, null, null);
			resolutions.save(tx, second);
			assertThat(resolutions.find(tx)).contains(second);
		});
	}

	@Test
	void onlyTheLastLotOfResolutionsStaysInTheTransaction() {
		long a = save("-10.00").id();
		long b = save("-20.00").id();
		Resolution reported = new Resolution(null, null, null, "PIX", NameSource.REPORTED, null, null, null, null);
		resolutions.save(a, reported);
		resolutions.save(b, reported);

		inTransaction.executeWithoutResult(status -> {
			resolutions.findByTransactions(List.of(a));
			assertThat(sqlOf(nothing -> resolutions.find(a))).as("o lote de agora fica").isEmpty();
			resolutions.findByTransactions(List.of(b));
			assertThat(sqlOf(nothing -> resolutions.find(b))).isEmpty();
			assertThat(sqlOf(nothing -> resolutions.find(a))).as("o lote seguinte esquece o anterior").hasSize(1);
		});
	}

	@Test
	void aResolutionGoneWithItsTransactionIsForgotten() {
		Transaction gone = save("-10.00");
		resolutions.save(gone.id(), new Resolution(null, null, null, "PIX", NameSource.REPORTED, null, null, null, null));

		inTransaction.executeWithoutResult(status -> {
			assertThat(resolutions.find(gone.id())).isPresent();
			transactions.saveAll(List.of(), List.of(gone.id()));
			assertThat(resolutions.find(gone.id())).as("apagada em cascata com a transação").isEmpty();
		});
	}

	@Test
	void aMarkReadIsNotReadAgainUntilItIsSavedOrDeleted() {
		long tx = save("-10.00").id();
		long other = save("-20.00").id();
		ReviewMark mark = new ReviewMark(tx, tx, false);
		marks.save(mark);

		inTransaction.executeWithoutResult(status -> {
			assertThat(marks.findByTransaction(tx)).contains(mark);
			assertThat(marks.findByTransaction(other)).isEmpty();
			assertThat(sqlOf(nothing -> {
				assertThat(marks.findByTransaction(tx)).contains(mark);
				assertThat(marks.findByTransaction(other)).isEmpty();
			})).isEmpty();
			assertThat(sqlOf(nothing -> assertThat(marks.findByTransactions(List.of(other, tx))).containsExactly(mark)))
				.as("o lote vai ao banco e não fica na transação")
				.hasSize(1);

			ReviewMark remembered = new ReviewMark(tx, tx, true);
			marks.save(remembered);
			assertThat(marks.findByTransaction(tx)).contains(remembered);
			marks.delete(tx);
			assertThat(marks.findByTransaction(tx)).isEmpty();
		});
	}

	private Transaction save(String amount) {
		Entry fact = Entry.fact(checking, new BigDecimal(amount), DAY, EntryStatus.POSTED, Channel.PIX, "PIX", null);
		return transactions.save(Transaction.pending(DAY, fact, suspense));
	}

}
