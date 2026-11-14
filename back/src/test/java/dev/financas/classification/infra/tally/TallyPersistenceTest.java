package dev.financas.classification.infra.tally;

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
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * Os agregados do histórico no SQL (#558, etapa 3): a consulta dá os mesmos grupos que a contagem em Java sobre as
 * mesmas transações.
 */
class TallyPersistenceTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	@TempDir
	Path dir;

	private JdbcTransactionRepository transactions;

	private JdbcTallyRepository tallies;

	private Account checking;

	private Account card;

	private Account suspense;

	private Account market;

	private Account restaurants;

	@BeforeEach
	void setUp() {
		JdbcClient jdbc = TestDatabase.copyIn(dir);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		transactions = new JdbcTransactionRepository(jdbc);
		tallies = new JdbcTallyRepository(jdbc);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		card = accounts.save(Account.tracked("Cartão", AccountType.CREDIT_CARD, null, LocalDate.of(2020, 1, 1), 1));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		restaurants = accounts.save(Account.category("Restaurantes", AccountClass.EXPENSE, 1));
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
	}

	private Transaction pending(Account account, String amount, LocalDate day, ReportedCounterparty counterparty) {
		Entry fact = Entry.fact(account, new BigDecimal(amount), day, EntryStatus.POSTED, Channel.PIX, "PIX",
				counterparty);
		return Transaction.pending(day, fact, suspense);
	}

	private void classified(Account account, String amount, LocalDate day, ReportedCounterparty counterparty,
			Account to) {
		transactions.save(pending(account, amount, day, counterparty).classify(to, ClassificationSource.MANUAL));
	}

	@Test
	void theGuessGroupsAreTheJavaCountOverTheSameTransactions() {
		ReportedCounterparty padaria = new ReportedCounterparty("Padaria Pão", null, PersonType.COMPANY, null);
		ReportedCounterparty padariaComDocumento = new ReportedCounterparty("Padaria Pão", "12345678000190",
				PersonType.COMPANY, null);
		ReportedCounterparty pessoa = new ReportedCounterparty("Beltrano", "123.456.789-09", PersonType.INDIVIDUAL,
				new CounterpartyAccount("033", "1", "999"));
		ReportedCounterparty soConta = new ReportedCounterparty(null, null, null, new CounterpartyAccount(null, null, "42"));
		classified(checking, "-12.00", DAY.plusDays(9), padaria, restaurants);
		classified(checking, "-10.00", DAY, padaria, restaurants);
		classified(card, "-11.00", DAY.plusDays(2), padaria, restaurants);
		classified(checking, "-15.00", DAY.plusDays(1), padaria, market);
		classified(checking, "15.00", DAY.minusDays(3), padaria, restaurants);
		classified(checking, "-9.00", DAY, padariaComDocumento, market);
		classified(checking, "-50.00", DAY.plusDays(4), pessoa, market);
		classified(checking, "-50.00", DAY.plusDays(4), pessoa, market);
		classified(checking, "-7.00", DAY.plusDays(5), null, market);
		classified(checking, "-7.00", DAY.plusDays(6), soConta, market);
		transactions.save(pending(checking, "-8.00", DAY, padaria));
		transactions.save(pending(checking, "-20.00", DAY.plusDays(3), padaria)
			.split(List.of(new Allocation(market, new BigDecimal("12.00")),
					new Allocation(restaurants, new BigDecimal("8.00"))), ClassificationSource.MANUAL));

		List<CategoryGuesses.Tally> found = tallies.classified();

		assertThat(found).isEqualTo(CategoryGuesses.tallies(transactions.findAll()));
		assertThat(found).hasSize(7);
		assertThat(found.getFirst().direction().name()).isEqualTo("IN");
	}

	@Test
	void noHistoryNoGroups() {
		assertThat(tallies.classified()).isEmpty();
	}
}
