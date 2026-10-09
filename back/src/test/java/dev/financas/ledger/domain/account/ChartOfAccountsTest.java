package dev.financas.ledger.domain.account;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaSubcategoria;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.Contas;

class ChartOfAccountsTest {

	@Test
	void nameAlreadyUsedIgnoringCaseIsRefused() {
		ChartOfAccounts chart = new ChartOfAccounts(List.of(umaCategoria("Mercado")));

		assertThatThrownBy(() -> chart.ensureNameAvailable("  mercado ", null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("Já existe uma categoria chamada \"Mercado\"");
	}

	@Test
	void archivedAccountsKeepTheirNames() {
		ChartOfAccounts chart = new ChartOfAccounts(List.of(umaCategoria("Mercado").archive()));

		assertThatThrownBy(() -> chart.ensureNameAvailable("Mercado", null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("Já existe uma categoria chamada \"Mercado\" (arquivada)");
	}

	@Test
	void categoryCannotTakeTheNameOfAnAccount() {
		ChartOfAccounts chart = new ChartOfAccounts(List.of(umaCorrente()));

		assertThatThrownBy(() -> chart.ensureNameAvailable("SANTANDER", null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("Já existe uma conta chamada \"Santander\"");
	}

	@Test
	void renamingToItsOwnNameIsFine() {
		Account mercado = umaCategoria("Mercado");
		ChartOfAccounts chart = new ChartOfAccounts(List.of(mercado));

		chart.ensureNameAvailable("MERCADO", mercado.id());
		chart.ensureNameAvailable("Feira", null);
	}

	@Test
	void unsavedAccountsAreNotTheSameAccount() {
		ChartOfAccounts chart = new ChartOfAccounts(List.of())
			.with(Account.system(SystemAccount.SUSPENSE))
			.with(Account.system(SystemAccount.OPENING_BALANCE));

		assertThat(chart.accounts()).hasSize(2);
		assertThatThrownBy(() -> chart.ensureNameAvailable("a classificar", null))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void archivingTheParentArchivesItsChildren() {
		Account lazer = umaCategoria("Lazer");
		Account futebol = umaSubcategoria(lazer, "Futebol");
		Account cinema = umaSubcategoria(lazer, "Cinema").archive();
		Account mercado = umaCategoria("Mercado");
		ChartOfAccounts chart = new ChartOfAccounts(List.of(lazer, futebol, cinema, mercado));

		List<Account> changed = chart.archive(lazer.id());

		assertThat(changed).extracting(Account::id).containsExactly(lazer.id(), futebol.id());
		assertThat(changed).allMatch(Account::archived);
	}

	@Test
	void restoringAChildRequiresAnActiveParent() {
		Account lazer = umaCategoria("Lazer");
		Account futebol = umaSubcategoria(lazer, "Futebol");
		ChartOfAccounts chart = new ChartOfAccounts(List.of(lazer.archive(), futebol.archive()));

		assertThatThrownBy(() -> chart.restore(futebol.id()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("Restaure \"Lazer\" antes de \"Futebol\"");
	}

	@Test
	void restoringTheParentDoesNotRestoreTheChildren() {
		Account lazer = umaCategoria("Lazer");
		Account futebol = umaSubcategoria(lazer, "Futebol");
		ChartOfAccounts chart = new ChartOfAccounts(List.of(lazer.archive(), futebol.archive()));

		assertThat(chart.restore(lazer.id()).archived()).isFalse();
		ChartOfAccounts after = chart.with(chart.restore(lazer.id()));
		assertThat(after.restore(futebol.id()).archived()).isFalse();
	}

	@Test
	void unknownAccountIsRefused() {
		ChartOfAccounts chart = new ChartOfAccounts(List.of());
		assertThatThrownBy(() -> chart.archive(42L)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void nextPositionIsAfterTheLastSibling() {
		Account lazer = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 0));
		Account mercado = Contas.persistida(Account.category("Mercado", AccountClass.EXPENSE, 3));
		Account futebol = Contas.persistida(Account.childOf(lazer, "Futebol", 5));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(lazer, mercado, futebol));

		assertThat(chart.nextPosition(null)).isEqualTo(4);
		assertThat(chart.nextPosition(lazer.id())).isEqualTo(6);
		assertThat(chart.nextPosition(mercado.id())).isZero();
	}
	@Test
	void movingUpSwapsThePositionWithTheActiveSiblingAbove() {
		Account market = Contas.persistida(Account.category("Mercado", AccountClass.EXPENSE, 0));
		Account leisure = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 1));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(market, leisure));

		assertThat(chart.move(leisure.id(), ChartOfAccounts.Direction.UP))
			.containsExactly(leisure.withPosition(0), market.withPosition(1));
	}

	@Test
	void movingDownSwapsWithTheSiblingBelow() {
		Account market = Contas.persistida(Account.category("Mercado", AccountClass.EXPENSE, 0));
		Account leisure = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 1));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(market, leisure));

		assertThat(chart.move(market.id(), ChartOfAccounts.Direction.DOWN))
			.containsExactly(market.withPosition(1), leisure.withPosition(0));
	}

	@Test
	void atTheEndsNothingMoves() {
		Account market = Contas.persistida(Account.category("Mercado", AccountClass.EXPENSE, 0));
		Account leisure = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 1));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(market, leisure));

		assertThat(chart.move(market.id(), ChartOfAccounts.Direction.UP)).isEmpty();
		assertThat(chart.move(leisure.id(), ChartOfAccounts.Direction.DOWN)).isEmpty();
	}

	@Test
	void archivedSiblingsAreSkipped() {
		Account market = Contas.persistida(Account.category("Mercado", AccountClass.EXPENSE, 0));
		Account old = Contas.persistida(Account.category("Antiga", AccountClass.EXPENSE, 1)).archive();
		Account leisure = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 2));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(market, old, leisure));

		assertThat(chart.move(leisure.id(), ChartOfAccounts.Direction.UP))
			.containsExactly(leisure.withPosition(0), market.withPosition(2));
	}

	@Test
	void siblingsAreOfTheSameParentAndTheSameClass() {
		Account leisure = Contas.persistida(Account.category("Lazer", AccountClass.EXPENSE, 0));
		Account salary = Contas.persistida(Account.category("Salário", AccountClass.INCOME, 1));
		Account football = Contas.persistida(Account.childOf(leisure, "Futebol", 2));
		Account music = Contas.persistida(Account.category("Música", AccountClass.EXPENSE, 3));
		ChartOfAccounts chart = new ChartOfAccounts(List.of(leisure, salary, football, music));

		assertThat(chart.move(music.id(), ChartOfAccounts.Direction.UP))
			.containsExactly(music.withPosition(0), leisure.withPosition(3));
		assertThat(chart.move(football.id(), ChartOfAccounts.Direction.UP)).isEmpty();
	}

	@Test
	void aSystemAccountDoesNotMove() {
		Account suspense = Contas.aClassificar();
		ChartOfAccounts chart = new ChartOfAccounts(List.of(suspense));

		assertThatThrownBy(() -> chart.move(suspense.id(), ChartOfAccounts.Direction.DOWN))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("\"A classificar\" é usada pelo sistema e não muda de lugar");
	}
}
