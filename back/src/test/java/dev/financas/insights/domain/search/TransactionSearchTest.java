package dev.financas.insights.domain.search;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Contas.umaSubcategoria;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.Transaction;

/** Busca e filtros da tela Transações (porte do filtro da tela do v0, pela natureza derivada). */
class TransactionSearchTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account lazer = umaCategoria("Lazer");

	private final Account futebol = umaSubcategoria(lazer, "Futebol");

	private final Account mercado = umaCategoria("Mercado");

	private final Account receitas = umaCategoriaDeReceita("Receitas");

	private final List<Account> accounts = List.of(corrente, poupanca, lazer, futebol, mercado, receitas, A_CLASSIFICAR);

	private final Transaction bola = umaPendente(corrente, "-55.00", DAY).classify(futebol, ClassificationSource.RULE)
		.withNote("mensalidade de agosto");

	private final Transaction show = umaPendente(corrente, "-120.00", DAY).classify(lazer, ClassificationSource.MANUAL)
		.withExtraordinary(true);

	private final Transaction zaffari = umaPendente(corrente, "-87.40", DAY).classify(mercado,
			ClassificationSource.MANUAL);

	private final Transaction salario = umaPendente(corrente, "4100.00", DAY).classify(receitas,
			ClassificationSource.AUTO);

	private final Transaction pendente = umaPendente(corrente, "-30.00", DAY);

	private final Transaction guardar = umaPendente(corrente, "-500.00", DAY)
		.join(umaPendente(poupanca, "500.00", DAY), ClassificationSource.MANUAL);

	private final List<Transaction> all = List.of(bola, show, zaffari, salario, pendente, guardar);

	private final Map<Long, SearchLabels> labels = Map.of(bola.id(), new SearchLabels("Futebol", "MANUAL", "João Pereira", 7L),
			zaffari.id(), new SearchLabels("Zaffari", "NICKNAME", "Companhia Zaffari", 8L), salario.id(),
			new SearchLabels("Salário", "RULE", "Empresa Ltda", null));

	private TransactionSearch search(TransactionFilter filter) {
		return TransactionSearch.of(all, filter, accounts, labels);
	}

	@Test
	void thePayeeFilterKeepsOnlyTheTransactionsOfThatPayee() {
		assertThat(search(new TransactionFilter(null, null, null, null, null, 7L, false)).transactions()).containsExactly(bola);
		assertThat(search(new TransactionFilter(null, null, null, null, null, 99L, false)).transactions()).isEmpty();
	}

	@Test
	void withoutFiltersEverythingComes() {
		assertThat(search(TransactionFilter.NONE).transactions()).containsExactlyElementsOf(all);
	}

	@Test
	void theQueryIgnoresCaseAndAccentsAndLooksAtNamePayeeNoteAndDescription() {
		assertThat(search(TransactionFilter.query("joao")).transactions()).containsExactly(bola);
		assertThat(search(TransactionFilter.query("SALÁRIO")).transactions()).containsExactly(salario);
		assertThat(search(TransactionFilter.query("agosto")).transactions()).containsExactly(bola);
		assertThat(search(TransactionFilter.query("pix -30")).transactions()).containsExactly(pendente);
	}

	@Test
	void theQueryFindsTheAmountWrittenEitherWay() {
		assertThat(search(TransactionFilter.query("87,40")).transactions()).containsExactly(zaffari);
		assertThat(search(TransactionFilter.query("87.40")).transactions()).containsExactly(zaffari);
		assertThat(search(TransactionFilter.query("4.100,00")).transactions()).containsExactly(salario);
	}

	@Test
	void theCategoryIncludesItsSubcategories() {
		assertThat(search(new TransactionFilter(null, lazer.id(), null, null, null, null, false)).transactions())
			.containsExactly(bola, show);
		assertThat(search(new TransactionFilter(null, futebol.id(), null, null, null, null, false)).transactions())
			.containsExactly(bola);
	}

	@Test
	void theNatureIsAnyOfTheParts() {
		assertThat(search(new TransactionFilter(null, null, Nature.TRANSFER, null, null, null, false)).transactions())
			.containsExactly(guardar);
		assertThat(search(new TransactionFilter(null, null, Nature.INCOME, null, null, null, false)).transactions())
			.containsExactly(salario);
		assertThat(search(new TransactionFilter(null, null, Nature.PENDING, null, null, null, false)).transactions())
			.containsExactly(pendente);
	}

	@Test
	void extraordinaryAndPendingFilter() {
		assertThat(search(new TransactionFilter(null, null, null, true, null, null, false)).transactions()).containsExactly(show);
		assertThat(search(new TransactionFilter(null, null, null, null, true, null, false)).transactions()).containsExactly(pendente);
		assertThat(search(new TransactionFilter(null, null, null, false, false, null, false)).transactions())
			.containsExactly(bola, zaffari, salario, guardar);
	}

	@Test
	void provisionalFilterKeepsOnlyWhatIsStillPendingAtTheBankAndCombinesWithTheOthers() {
		Transaction naoEfetivada = umaPendente(umFato(corrente, "-19.90", DAY, EntryStatus.PENDING)).classify(mercado,
				ClassificationSource.MANUAL);
		Transaction naoEfetivadaPendente = umaPendente(umFato(corrente, "-8.00", DAY, EntryStatus.PENDING));
		List<Transaction> txs = List.of(zaffari, naoEfetivada, pendente, naoEfetivadaPendente);

		assertThat(TransactionSearch.of(txs, new TransactionFilter(null, null, null, null, null, null, true), accounts,
				labels).transactions()).containsExactly(naoEfetivada, naoEfetivadaPendente);
		assertThat(TransactionSearch.of(txs, new TransactionFilter(null, null, null, null, true, null, true), accounts,
				labels).transactions()).containsExactly(naoEfetivadaPendente);
		assertThat(TransactionSearch.of(txs, new TransactionFilter(null, null, null, null, null, null, false), accounts,
				labels).transactions()).containsExactly(zaffari, naoEfetivada, pendente, naoEfetivadaPendente);
	}

	@Test
	void theSpendingInViewCountsExpensesAndPendingOutflowsOnly() {
		assertThat(search(TransactionFilter.NONE).spent()).isEqualTo(valor("292.40"));
		assertThat(search(new TransactionFilter(null, lazer.id(), null, null, null, null, false)).spent())
			.isEqualTo(valor("175.00"));
	}

	@Test
	void theThousandsSeparatorOnlyAppearsAfterTheFirstDigits() {
		Transaction cem = umaPendente(corrente, "-100.00", DAY).classify(mercado, ClassificationSource.MANUAL);
		TransactionSearch found = TransactionSearch.of(List.of(cem), TransactionFilter.query("100,00"), accounts,
				Map.of());

		assertThat(found.transactions()).containsExactly(cem);
		assertThat(TransactionSearch.of(List.of(cem), TransactionFilter.query(".100,00"), accounts, Map.of())
			.transactions()).isEmpty();
	}

	@Test
	void theNatureFilterLeavesOutTheTransactionsOfOtherNatures() {
		assertThat(search(new TransactionFilter(null, null, Nature.EXPENSE, null, null, null, false)).transactions())
			.containsExactly(bola, show, zaffari);
	}
}
