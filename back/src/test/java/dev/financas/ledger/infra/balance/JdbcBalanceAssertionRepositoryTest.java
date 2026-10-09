package dev.financas.ledger.infra.balance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.financas.boot.support.TestDatabase;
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
}
