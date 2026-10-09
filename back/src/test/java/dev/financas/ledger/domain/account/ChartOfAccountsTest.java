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
}
