package dev.financas.ledger.infra.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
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
}
