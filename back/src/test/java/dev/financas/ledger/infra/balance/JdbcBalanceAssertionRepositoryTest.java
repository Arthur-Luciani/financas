package dev.financas.ledger.infra.balance;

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
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.infra.account.JdbcAccountRepository;

class JdbcBalanceAssertionRepositoryTest {

	@TempDir
	Path dir;

	private JdbcBalanceAssertionRepository anchors;

	private long checking;

	@BeforeEach
	void setUp() {
		var jdbc = TestDatabase.copyIn(dir);
		anchors = new JdbcBalanceAssertionRepository(jdbc);
		checking = new JdbcAccountRepository(jdbc, TestDatabase.JSON)
			.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0))
			.id();
	}

	@Test
	void anAnchorGoesAndComesBackAndTheAnchorsComeByDate() {
		BalanceAssertion end = new BalanceAssertion(checking, LocalDate.of(2026, 8, 31), new BigDecimal("1234.56"), 7L);
		BalanceAssertion start = new BalanceAssertion(checking, LocalDate.of(2026, 8, 1), new BigDecimal("-10.00"), null);

		anchors.save(end);
		anchors.save(start);

		assertThat(anchors.findByAccount(checking)).containsExactly(start, end);
	}

	@Test
	void aNewerAnchorOnTheSameDayReplacesTheOlder() {
		LocalDate day = LocalDate.of(2026, 8, 31);
		anchors.save(new BalanceAssertion(checking, day, new BigDecimal("100.00"), null));

		anchors.save(new BalanceAssertion(checking, day, new BigDecimal("150.00"), null));

		assertThat(anchors.findByAccount(checking)).singleElement()
			.extracting(BalanceAssertion::balance)
			.isEqualTo(new BigDecimal("150.00"));
	}

	@Test
	void theAnchorsOfAnAccountAreReadOnceATransactionUntilOneOfItsAnchorsIsSaved() {
		DataSource observed = TestDatabase.observedDataSourceIn(dir.resolve("observado"));
		JdbcClient jdbc = JdbcClient.create(observed);
		JdbcBalanceAssertionRepository inTransaction = new JdbcBalanceAssertionRepository(jdbc,
				new SpringTransactionReads());
		long santander = new JdbcAccountRepository(jdbc, TestDatabase.JSON)
			.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0))
			.id();
		long nubank = new JdbcAccountRepository(jdbc, TestDatabase.JSON)
			.save(Account.tracked("Nubank", AccountType.CHECKING, null, null, 1))
			.id();
		BalanceAssertion first = new BalanceAssertion(santander, LocalDate.of(2026, 8, 1), new BigDecimal("10.00"), null);
		inTransaction.save(first);

		new TransactionTemplate(new DataSourceTransactionManager(observed)).executeWithoutResult(status -> {
			assertThat(inTransaction.findByAccounts(List.of(santander, nubank))).containsOnlyKeys(santander);
			WorkUnit unit = WorkUnit.open("âncoras");
			try {
				assertThat(inTransaction.findByAccount(santander)).containsExactly(first);
				assertThat(inTransaction.findByAccount(nubank)).isEmpty();
				assertThat(inTransaction.findByAccounts(List.of(nubank, santander))).containsOnlyKeys(santander);
			}
			finally {
				unit.close();
			}
			assertThat(unit.executions()).isEmpty();

			BalanceAssertion second = new BalanceAssertion(santander, LocalDate.of(2026, 9, 1), new BigDecimal("20.00"),
					null);
			inTransaction.save(second);
			assertThat(inTransaction.findByAccount(santander)).containsExactly(first, second);
		});
	}
}
