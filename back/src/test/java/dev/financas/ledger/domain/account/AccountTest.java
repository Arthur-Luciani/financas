package dev.financas.ledger.domain.account;

import static dev.financas.ledger.domain.Contas.aClassificar;
import static dev.financas.ledger.domain.Contas.aReceber;
import static dev.financas.ledger.domain.Contas.persistida;
import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umCartao;
import static dev.financas.ledger.domain.Contas.umDevedor;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaSubcategoria;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;

class AccountTest {

	@Test
	void trackedAccountTakesTheClassOfItsType() {
		assertThat(umaCorrente().klass()).isEqualTo(AccountClass.ASSET);
		assertThat(umCartao().klass()).isEqualTo(AccountClass.LIABILITY);
	}

	@Test
	void categoryIsAnExpenseOrAnIncomeAccount() {
		assertThat(umaCategoria("Mercado").klass()).isEqualTo(AccountClass.EXPENSE);
		assertThat(umaCategoriaDeReceita("Salário").klass()).isEqualTo(AccountClass.INCOME);
		assertThat(umaCategoria("Mercado").type()).isEqualTo(AccountType.CATEGORY);
	}

	@Test
	void categoryCannotBeAnAssetAccount() {
		assertThatThrownBy(() -> Account.category("Mercado", AccountClass.ASSET, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void typeMustAllowTheClass() {
		assertThatThrownBy(() -> new Account(1L, "Cartão", AccountClass.ASSET, AccountType.CREDIT_CARD, null, 0, false,
				null, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Uma conta do tipo cartão de crédito não pode ser de ativo");
	}

	@Test
	void requireSystemNamesTheExpectedAccount() {
		aClassificar().requireSystem(SystemAccount.SUSPENSE);
		assertThatThrownBy(() -> umaCategoria("Mercado").requireSystem(SystemAccount.OPENING_BALANCE))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Esperada a conta \"Saldo inicial\"");
	}

	@Test
	void categoryOrSystemIsNotCreatedAsATrackedAccount() {
		assertThatThrownBy(() -> Account.tracked("Mercado", AccountType.CATEGORY, null, null, 0))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Account.tracked("Ajuste", AccountType.SYSTEM, null, null, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void nameIsRequired() {
		assertThatThrownBy(() -> Account.category("   ", AccountClass.EXPENSE, 0))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("O nome não pode ficar vazio");
		assertThatThrownBy(() -> Account.category(null, AccountClass.EXPENSE, 0))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	void nameHasAtMostFortyCharacters() {
		assertThat(Account.category("a".repeat(40), AccountClass.EXPENSE, 0).name()).hasSize(40);
		assertThatThrownBy(() -> Account.category("a".repeat(41), AccountClass.EXPENSE, 0))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Nome com no máximo 40 caracteres");
	}

	@Test
	void nameIsTrimmedAndInnerSpacesCollapse() {
		assertThat(Account.category("  Lazer   e   esporte ", AccountClass.EXPENSE, 0).name())
			.isEqualTo("Lazer e esporte");
	}

	@Test
	void childTakesClassAndTypeOfItsParent() {
		Account lazer = umaCategoria("Lazer");
		Account futebol = umaSubcategoria(lazer, "Futebol");

		assertThat(futebol.parentId()).isEqualTo(lazer.id());
		assertThat(futebol.klass()).isEqualTo(AccountClass.EXPENSE);
		assertThat(futebol.type()).isEqualTo(AccountType.CATEGORY);
		assertThat(futebol.isTopLevel()).isFalse();

		assertThat(umaSubcategoria(umaCategoriaDeReceita("Receitas"), "Salário").klass())
			.isEqualTo(AccountClass.INCOME);
	}

	@Test
	void hierarchyHasTwoLevels() {
		Account futebol = umaSubcategoria(umaCategoria("Lazer"), "Futebol");
		assertThatThrownBy(() -> Account.childOf(futebol, "Society", 0)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void childOfAnArchivedParentIsRefused() {
		Account lazer = umaCategoria("Lazer").archive();
		assertThatThrownBy(() -> Account.childOf(lazer, "Futebol", 0))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("\"Lazer\" está arquivada");
	}

	@Test
	void systemAccountHasNoChildren() {
		assertThatThrownBy(() -> Account.childOf(aClassificar(), "Outros", 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void systemAccountsHaveTheirFixedShape() {
		assertThat(aClassificar().name()).isEqualTo("A classificar");
		assertThat(aClassificar().klass()).isEqualTo(AccountClass.EQUITY);
		assertThat(saldoInicial().name()).isEqualTo("Saldo inicial");
		assertThat(saldoInicial().klass()).isEqualTo(AccountClass.EQUITY);
		assertThat(propriasNaoAcompanhadas().name()).isEqualTo("Contas próprias não acompanhadas");
		assertThat(propriasNaoAcompanhadas().klass()).isEqualTo(AccountClass.ASSET);
		assertThat(propriasNaoAcompanhadas().type()).isEqualTo(AccountType.OWN_UNTRACKED);
		assertThat(aClassificar().isSystem(SystemAccount.SUSPENSE)).isTrue();
	}

	@Test
	void incomeAndYieldAreSystemCategoriesOfIncome() {
		Account income = Account.system(SystemAccount.INCOME);
		Account yield = Account.system(SystemAccount.YIELD);

		assertThat(income.name()).isEqualTo("Receitas");
		assertThat(yield.name()).isEqualTo("Rendimentos");
		assertThat(List.of(income, yield)).allSatisfy(account -> {
			assertThat(account.klass()).isEqualTo(AccountClass.INCOME);
			assertThat(account.isCategory()).isTrue();
			assertThat(account.isTopLevel()).isTrue();
		});
	}

	@Test
	void incomeSystemCategoryIsNeitherRenamedNorArchivedNorParent() {
		Account income = persistida(Account.system(SystemAccount.INCOME));
		assertThatThrownBy(() -> income.rename("Entradas")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(income::archive).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> Account.childOf(income, "Salário", 0)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void systemCodeMustMatchTheShapeOfTheSystemAccount() {
		assertThatThrownBy(() -> new Account(1L, "A classificar", AccountClass.EXPENSE, AccountType.CATEGORY, null, 0,
				false, SystemAccount.SUSPENSE, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void systemAccountIsNeitherArchivedNorRenamed() {
		Account suspense = aClassificar();
		assertThatThrownBy(suspense::archive).isInstanceOf(IllegalStateException.class)
			.hasMessage("\"A classificar\" é usada pelo sistema e não pode ser arquivada");
		assertThatThrownBy(() -> suspense.rename("Pendentes")).isInstanceOf(IllegalStateException.class)
			.hasMessage("\"A classificar\" é usada pelo sistema e não pode ser renomeada");
	}

	@Test
	void renameValidatesTheNewName() {
		Account mercado = umaCategoria("Mercado");
		assertThat(mercado.rename(" Supermercado ").name()).isEqualTo("Supermercado");
		assertThat(mercado.rename("Supermercado").id()).isEqualTo(mercado.id());
		assertThatThrownBy(() -> mercado.rename("")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void archiveAndRestore() {
		Account mercado = umaCategoria("Mercado");
		assertThat(mercado.archive().archived()).isTrue();
		assertThat(mercado.archive().restore().archived()).isFalse();
	}

	@Test
	void closedAccountRefusesEntriesAfterTheClosingDate() {
		Account corrente = umaCorrente().close(LocalDate.of(2026, 8, 31));

		assertThat(corrente.acceptsEntryOn(LocalDate.of(2026, 8, 31))).isTrue();
		assertThat(corrente.acceptsEntryOn(LocalDate.of(2026, 9, 1))).isFalse();
		assertThat(umaCorrente().acceptsEntryOn(LocalDate.of(2099, 1, 1))).isTrue();
	}

	@Test
	void accountCannotCloseBeforeItOpens() {
		Account corrente = umaCorrente();
		assertThatThrownBy(() -> corrente.close(corrente.openedOn().minusDays(1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void categoryAndSystemAccountAreNotClosed() {
		assertThatThrownBy(() -> umaCategoria("Mercado").close(LocalDate.of(2026, 1, 1)))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> aClassificar().close(LocalDate.of(2026, 1, 1)))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void detailsBelongOnlyToAccountsThatAreNotCategories() {
		assertThatThrownBy(() -> new Account(1L, "Mercado", AccountClass.EXPENSE, AccountType.CATEGORY, null, 0, false,
				null, null, null, new BankDetails("Santander", "1")))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void receivableIsAnAssetThatTheSourceNeverFeeds() {
		Account mae = aReceber();
		Account devedor = Account.childOf(mae, "Ana e Bruno", 0);

		assertThat(mae.isTopLevel()).isTrue();
		assertThat(mae.klass()).isEqualTo(AccountClass.ASSET);
		assertThat(mae.type()).isEqualTo(AccountType.RECEIVABLE);
		assertThat(mae.ref().isTracked()).isFalse();
		assertThat(devedor.type()).isEqualTo(AccountType.RECEIVABLE);
		assertThat(devedor.klass()).isEqualTo(AccountClass.ASSET);
		assertThatThrownBy(() -> Account.tracked("A receber", AccountType.RECEIVABLE, null, null, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aFactEntryInAReceivableAccountIsRefused() {
		Account devedor = umDevedor("Ana");

		assertThatThrownBy(() -> Entry.fact(devedor, new BigDecimal("10.00"), LocalDate.of(2026, 8, 1), EntryStatus.POSTED,
				null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Lançamento de fato só numa conta acompanhada");
	}

	@Test
	void refCarriesWhatNeverChangesInTheAccount() {
		Account corrente = umaCorrente();
		AccountRef ref = corrente.ref();

		assertThat(ref.id()).isEqualTo(corrente.id());
		assertThat(ref.klass()).isEqualTo(AccountClass.ASSET);
		assertThat(ref.isTracked()).isTrue();
		assertThat(umaCategoria("Mercado").ref().isTracked()).isFalse();
		assertThat(propriasNaoAcompanhadas().ref().isTracked()).isFalse();
		assertThat(aClassificar().ref().isSystem(SystemAccount.SUSPENSE)).isTrue();
	}

	@Test
	void refRequiresAPersistedAccount() {
		Account nova = Account.category("Mercado", AccountClass.EXPENSE, 0);
		assertThatThrownBy(nova::ref).isInstanceOf(IllegalStateException.class);
		assertThat(persistida(nova).ref().id()).isPositive();
	}

	@Test
	void classTellsTheNormalSign() {
		BigDecimal debt = new BigDecimal("-500.00");
		assertThat(AccountClass.LIABILITY.toNormal(debt)).isEqualByComparingTo("500.00");
		assertThat(AccountClass.ASSET.toNormal(new BigDecimal("-10.00"))).isEqualByComparingTo("-10.00");
		assertThat(AccountClass.INCOME.toNormal(new BigDecimal("-4100.00"))).isEqualByComparingTo("4100.00");
		assertThat(AccountClass.EXPENSE.toNormal(new BigDecimal("87.40"))).isEqualByComparingTo("87.40");
		assertThat(AccountClass.EQUITY.toNormal(new BigDecimal("-1234.56"))).isEqualByComparingTo("1234.56");
	}

	@Test
	void normalSignFollowsTheClass() {
		assertThat(AccountClass.ASSET.normalSign()).isEqualTo(1);
		assertThat(AccountClass.EXPENSE.normalSign()).isEqualTo(1);
		assertThat(AccountClass.LIABILITY.normalSign()).isEqualTo(-1);
		assertThat(AccountClass.INCOME.normalSign()).isEqualTo(-1);
		assertThat(AccountClass.EQUITY.normalSign()).isEqualTo(-1);
	}
}
