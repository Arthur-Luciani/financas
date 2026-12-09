package dev.financas.ledger.infra.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.history.infra.SpringTransactionReads;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.SystemAccount;

class JdbcAccountRepositoryTest {

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcAccountRepository accounts;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
	}

	@Test
	void theMigrationCreatesTheSystemAccountsWithTheirFixedShape() {
		for (SystemAccount code : SystemAccount.values()) {
			Account account = accounts.findSystem(code);
			Account expected = Account.system(code);

			assertThat(account.id()).isNotNull();
			assertThat(account).usingRecursiveComparison().ignoringFields("id").isEqualTo(expected);
		}
	}

	@Test
	void aTrackedAccountGoesAndComesBackWithItsDetails() {
		Account checking = Account.tracked("Santander", AccountType.CHECKING,
				new BankDetails("Santander", "0001 / 12345-6"), LocalDate.of(2020, 1, 1), 0);

		Account saved = accounts.save(checking);

		assertThat(saved.id()).isNotNull();
		assertThat(accounts.findById(saved.id())).contains(saved);
		assertThat(saved).usingRecursiveComparison().ignoringFields("id").isEqualTo(checking);
	}

	@Test
	void aChildCategoryKeepsItsParent() {
		Account food = accounts.save(Account.category("Alimentação", AccountClass.EXPENSE, 0));

		Account market = accounts.save(Account.childOf(food, "Mercado", 0));

		assertThat(accounts.findById(market.id()).orElseThrow().parentId()).isEqualTo(food.id());
	}

	@Test
	void savingAgainUpdatesNamePositionArchivingAndClosing() {
		Account checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, null, 0));

		Account changed = accounts.save(checking.rename("Conta Santander").withPosition(3).archive()
			.close(LocalDate.of(2026, 9, 30)));

		assertThat(accounts.findById(checking.id())).contains(changed);
		assertThat(changed.name()).isEqualTo("Conta Santander");
		assertThat(changed.position()).isEqualTo(3);
		assertThat(changed.archived()).isTrue();
		assertThat(changed.closedOn()).isEqualTo(LocalDate.of(2026, 9, 30));
	}

	@Test
	void savingWithAnIdThatIsNotThereRecreatesTheAccountWithThatId() {
		Account market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		accounts.delete(market.id());

		Account restored = accounts.save(market);

		assertThat(restored).isEqualTo(market);
	}

	@Test
	void theDatabaseRefusesASecondNameThatDiffersOnlyInAsciiCase() {
		accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));

		assertThatThrownBy(() -> accounts.save(Account.category("MERCADO", AccountClass.EXPENSE, 1)))
			.isInstanceOf(DataAccessException.class);
	}

	@Test
	void findAllListsEveryAccountByPosition() {
		accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 5));

		assertThat(accounts.findAll()).extracting(Account::name)
			.containsExactly("A classificar", "Saldo inicial", "Contas próprias não acompanhadas", "Receitas",
					"Rendimentos", "Mercado");
	}

	@Test
	void theQuestionsAreAnsweredBySqlInsteadOfByTheWholePlan() {
		Account bank = accounts.save(Account.tracked("Banco", AccountType.CHECKING, null, null, 10));
		Account card = accounts.save(Account.tracked("Cartão", AccountType.CREDIT_CARD, null, null, 11));
		Account food = accounts.save(Account.category("Comida", AccountClass.EXPENSE, 12));
		Account fruit = accounts.save(Account.childOf(food, "Frutas", 0));
		Account receivable = accounts.save(Account.receivable("A receber", 13));
		Account debtor = accounts.save(Account.childOf(receivable, "Ana", 0));

		assertThat(accounts.hasChildren(food.id())).isTrue();
		assertThat(accounts.hasChildren(fruit.id())).isFalse();
		assertThat(accounts.findChildren(food.id())).containsExactly(fruit);
		assertThat(accounts.findSiblings(food.id(), AccountClass.EXPENSE)).containsExactly(fruit);
		assertThat(accounts.findSiblings(null, AccountClass.ASSET)).contains(bank, receivable).doesNotContain(card, food);
		assertThat(accounts.findNameCandidates("Banco")).contains(bank).doesNotContain(food);
		assertThat(accounts.findNameCandidates("BANCO")).contains(bank);
		assertThat(accounts.findByTypes(Arrays.stream(AccountType.values()).filter(AccountType::isTracked).toList())).contains(bank, card)
			.doesNotContain(food, receivable, debtor)
			.noneMatch(account -> account.system() != null);
		assertThat(accounts.findTopLevelOfType(AccountType.RECEIVABLE)).contains(receivable);
		assertThat(accounts.findChildrenOfType(AccountType.RECEIVABLE)).containsExactly(debtor);
		assertThat(accounts.nextPosition(food.id())).isEqualTo(1);
		assertThat(accounts.nextPosition(null)).isEqualTo(14);
	}

	@Test
	void theSystemAccountsAreReadOnceATransactionUntilAnAccountIsSavedOrDeleted() {
		DataSource observed = TestDatabase.observedDataSourceIn(dir.resolve("observado"));
		JdbcAccountRepository inTransaction = new JdbcAccountRepository(JdbcClient.create(observed),
				TestDatabase.JSON, new SpringTransactionReads());
		TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(observed));

		WorkUnit unit = WorkUnit.open("contas de sistema");
		try {
			transaction.executeWithoutResult(status -> {
				Account suspense = inTransaction.findSystem(SystemAccount.SUSPENSE);
				assertThat(inTransaction.findSystemAccounts(List.of(SystemAccount.INCOME, SystemAccount.SUSPENSE)))
					.extracting(Account::system)
					.containsExactlyInAnyOrder(SystemAccount.INCOME, SystemAccount.SUSPENSE);
				assertThat(inTransaction.findSystem(SystemAccount.SUSPENSE)).isEqualTo(suspense);
				assertThat(RepeatedStatementSensor.findings(unit)).isEmpty();

				Account market = inTransaction.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
				assertThat(inTransaction.findSystem(SystemAccount.SUSPENSE)).isEqualTo(suspense);

				inTransaction.delete(market.id());
				assertThat(inTransaction.findSystem(SystemAccount.SUSPENSE)).isEqualTo(suspense);
			});
			transaction.executeWithoutResult(status -> inTransaction.findSystem(SystemAccount.SUSPENSE));
		}
		finally {
			unit.close();
		}

		assertThat(unit.executions()).extracting(WorkUnit.Execution::sql)
			.filteredOn(sql -> sql.contains("system_code IN"))
			.hasSize(4);
	}

	@Test
	void anAccountReadByIdIsNotReadAgainInTheTransactionUntilAnAccountIsSaved() {
		DataSource observed = TestDatabase.observedDataSourceIn(dir.resolve("pelo-id"));
		JdbcAccountRepository inTransaction = new JdbcAccountRepository(JdbcClient.create(observed),
				TestDatabase.JSON, new SpringTransactionReads());
		TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(observed));
		Account market = inTransaction.save(Account.category("Mercado", AccountClass.EXPENSE, 1));
		Account fuel = inTransaction.save(Account.category("Combustível", AccountClass.EXPENSE, 0));

		transaction.executeWithoutResult(status -> {
			assertThat(inTransaction.findById(market.id())).contains(market);
			WorkUnit unit = WorkUnit.open("contas pelo id");
			try {
				assertThat(inTransaction.findById(market.id())).contains(market);
				assertThat(inTransaction.findByIds(List.of(market.id(), fuel.id()))).containsExactly(fuel, market);
				assertThat(inTransaction.findByIds(List.of(fuel.id(), market.id()))).containsExactly(fuel, market);
			}
			finally {
				unit.close();
			}
			assertThat(unit.executions()).as("só a conta ainda não lida vai ao banco").hasSize(1);

			inTransaction.save(market.rename("Supermercado"));
			assertThat(inTransaction.findById(market.id()).orElseThrow().name()).isEqualTo("Supermercado");
			inTransaction.delete(fuel.id());
			assertThat(inTransaction.findById(fuel.id())).isEmpty();
		});
	}
}
