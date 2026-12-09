package dev.financas.history.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

	@Test
	void readAllLoadsOnlyTheKeysThisTransactionHasNotReadInOneCall() {
		inTransaction.executeWithoutResult(status -> {
			assertThat(reads.readAll("transaction", List.of(1L, 2L), keys -> found(keys, 1L)))
				.containsExactly(Map.entry(1L, "1"));
			assertThat(reads.readAll("transaction", List.of(2L, 1L, 3L), keys -> found(keys, 1L, 2L, 3L)))
				.containsExactly(Map.entry(1L, "1"), Map.entry(3L, "3"));
		});

		// a chave 2 ficou como não achada na primeira leitura; só a 3 foi ao banco na segunda
		assertThat(loads).hasValue(2);
		assertThat(loadedKeys).containsExactly(List.of(1L, 2L), List.of(3L));
	}

	@Test
	void aWriteOfSomeKeysForgetsOnlyThem() {
		inTransaction.executeWithoutResult(status -> {
			reads.readAll("transaction", List.of(1L, 2L), keys -> found(keys, 1L, 2L));

			reads.wrote("transaction", List.of(2L));

			assertThat(reads.readAll("transaction", List.of(1L, 2L), keys -> found(keys, 1L, 2L)))
				.containsOnlyKeys(1L, 2L);
		});

		assertThat(loadedKeys).containsExactly(List.of(1L, 2L), List.of(2L));
	}

	@Test
	void aWriteOfSomeKeysInsideANewTransactionForgetsThemOutsideToo() {
		inTransaction.executeWithoutResult(status -> {
			reads.readAll("transaction", List.of(1L, 2L), keys -> found(keys, 1L, 2L));
			inNewTransaction.executeWithoutResult(inner -> reads.wrote("transaction", List.of(1L)));

			reads.readAll("transaction", List.of(1L, 2L), keys -> found(keys, 1L, 2L));
		});

		assertThat(loadedKeys).containsExactly(List.of(1L, 2L), List.of(1L));
	}

	private final List<List<Long>> loadedKeys = new ArrayList<>();

	/** O loader do {@code readAll}: acha só as chaves {@code existing} entre as pedidas. */
	private Map<Long, String> found(List<Long> keys, Long... existing) {
		loads.incrementAndGet();
		loadedKeys.add(List.copyOf(keys));
		Map<Long, String> result = new LinkedHashMap<>();
		keys.stream().filter(List.of(existing)::contains).forEach(key -> result.put(key, String.valueOf(key)));
		return result;
	}

}
