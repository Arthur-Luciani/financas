package dev.financas.history.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;

/** O que a transação já leu (ADR-0053): guardado nela, esquecido a cada gravação do tipo, solto quando ela termina. */
class SpringTransactionReadsTest {

	@TempDir
	Path dir;

	private final SpringTransactionReads reads = new SpringTransactionReads();

	private final AtomicInteger loads = new AtomicInteger();

	private TransactionTemplate inTransaction;

	private TransactionTemplate inNewTransaction;

	@BeforeEach
	void setUp() {
		DataSourceTransactionManager manager = new DataSourceTransactionManager(TestDatabase.observedDataSourceIn(dir));
		inTransaction = new TransactionTemplate(manager);
		inNewTransaction = new TransactionTemplate(manager);
		inNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	private Supplier<String> loader(String value) {
		return () -> {
			loads.incrementAndGet();
			return value;
		};
	}

	@Test
	void theSameReadInTheSameTransactionGoesToTheDatabaseOnce() {
		inTransaction.executeWithoutResult(status -> {
			assertThat(reads.read("account", "system", loader("a"))).isEqualTo("a");
			assertThat(reads.read("account", "system", loader("b"))).isEqualTo("a");
			assertThat(reads.read("account", 7L, loader("c"))).isEqualTo("c");
			assertThat(reads.read("payee", "system", loader("d"))).isEqualTo("d");
		});

		assertThat(loads).hasValue(3);
	}

	@Test
	void aWriteForgetsOnlyWhatWasReadOfItsKind() {
		inTransaction.executeWithoutResult(status -> {
			reads.read("account", "system", loader("a"));
			reads.read("payee", 1L, loader("p"));

			reads.wrote("account");

			assertThat(reads.read("account", "system", loader("b"))).isEqualTo("b");
			assertThat(reads.read("payee", 1L, loader("q"))).isEqualTo("p");
		});

		assertThat(loads).hasValue(3);
	}

	@Test
	void withoutATransactionEveryReadGoesToTheDatabase() {
		assertThat(reads.read("account", "system", loader("a"))).isEqualTo("a");
		assertThat(reads.read("account", "system", loader("b"))).isEqualTo("b");
		reads.wrote("account");

		assertThat(loads).hasValue(2);
	}

	@Test
	void nothingIsKeptAfterTheTransactionEndsCommittedOrRolledBack() {
		inTransaction.executeWithoutResult(status -> reads.read("account", "system", loader("a")));
		inTransaction.executeWithoutResult(status -> {
			assertThat(reads.read("account", "system", loader("b"))).isEqualTo("b");
			status.setRollbackOnly();
		});
		inTransaction.executeWithoutResult(status -> assertThat(reads.read("account", "system", loader("c")))
			.isEqualTo("c"));

		assertThat(loads).hasValue(3);
	}

	@Test
	void aNewTransactionInsideAnotherStartsEmptyAndGivesTheOuterReadsBack() {
		inTransaction.executeWithoutResult(status -> {
			reads.read("account", "system", loader("outer"));

			inNewTransaction.executeWithoutResult(inner -> {
				assertThat(reads.read("account", "system", loader("inner"))).isEqualTo("inner");
				assertThat(reads.read("account", "system", loader("again"))).isEqualTo("inner");
			});

			assertThat(reads.read("account", "system", loader("after"))).isEqualTo("outer");
		});

		assertThat(loads).hasValue(2);
	}

	@Test
	void aWriteInANewTransactionInsideAnotherForgetsTheKindOutsideToo() {
		inTransaction.executeWithoutResult(status -> {
			reads.read("account", "system", loader("outer"));
			reads.read("payee", 1L, loader("p"));

			inNewTransaction.executeWithoutResult(inner -> reads.wrote("account"));

			assertThat(reads.read("account", "system", loader("after"))).isEqualTo("after");
			assertThat(reads.read("payee", 1L, loader("q"))).isEqualTo("p");
		});

		assertThat(loads).hasValue(3);
	}

	@Test
	void aReadMadeWhileLoadingAnotherIsKeptToo() {
		inTransaction.executeWithoutResult(status -> {
			String outer = reads.read("transaction", 1L,
					() -> "t" + reads.read("account", "system", loader("a")) + loads.incrementAndGet());

			assertThat(outer).isEqualTo("ta2");
			assertThat(reads.read("transaction", 1L, loader("x"))).isEqualTo("ta2");
			assertThat(reads.read("account", "system", loader("y"))).isEqualTo("a");
		});

		assertThat(loads).hasValue(2);
	}

}
