package dev.financas.insights.infra.overview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.insights.domain.overview.Overview;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/** Os meses com pendente no SQL (#558, etapa 3): os mesmos que {@link Overview#toReview} conta em Java. */
class JdbcPendingMonthRepositoryTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	@TempDir
	Path dir;

	private JdbcTransactionRepository transactions;

	private JdbcPendingMonthRepository pending;

	private Account suspense;

	private Account checking;

	private Account card;

	private Account market;

	@BeforeEach
	void setUp() {
		JdbcClient jdbc = TestDatabase.copyIn(dir);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		transactions = new JdbcTransactionRepository(jdbc);
		pending = new JdbcPendingMonthRepository(jdbc);
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));
		card = accounts.save(Account.tracked("Cartão", AccountType.CREDIT_CARD, null, null, 1));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
	}

	private Transaction pending(Account account, String amount, LocalDate day) {
		Entry fact = Entry.fact(account, new BigDecimal(amount), day, EntryStatus.POSTED, Channel.PIX, "PIX", null);
		return Transaction.pending(day, fact, suspense);
	}

	@Test
	void thePendingMonthsAreTheJavaCount() {
		transactions.save(pending(checking, "-10.10", DAY));
		transactions.save(pending(checking, "-0.20", DAY.plusDays(1)));
		transactions.save(pending(card, "35.00", DAY.plusMonths(1)));
		transactions.save(pending(checking, "-7.00", DAY.minusMonths(2)).classify(market, ClassificationSource.MANUAL));
		transactions.save(pending(checking, "-20.00", DAY.minusMonths(1)));
		transactions.save(pending(checking, "-3.00", DAY).classify(market, ClassificationSource.MANUAL));
		List<Transaction> all = transactions.findAll();

		assertThat(pending.pendingMonths(List.of(checking.id(), card.id()))).isEqualTo(Overview.toReview(all))
			.hasSize(3);
		assertThat(pending.pendingMonths(List.of(card.id()))).singleElement()
			.satisfies(month -> assertThat(month.count()).isEqualTo(1));
		assertThat(pending.pendingMonths(List.of())).isEmpty();
	}
}
