package dev.financas.insights.domain.month;

import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.saldoInicial;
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
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O resumo do Mês (porte do {@code GetMonthSummaryUseCase} do v0, ADR-0003 e ADR-0014, item 5): o
 * gasto pelas contas de despesa, as entradas pelas de receita, o resto fora.
 */
class MonthSummaryTest {

	private static final YearMonth AUGUST = YearMonth.of(2026, 8);

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account mercado = umaCategoria("Mercado");

	private final Account lazer = umaCategoria("Lazer");

	private final Account futebol = umaSubcategoria(lazer, "Futebol");

	private final Account cinema = umaSubcategoria(lazer, "Cinema");

	private final Account salario = umaCategoriaDeReceita("Salário");

	private final Account rendimentos = umaCategoriaDeReceita("Rendimentos");

	private final Account proprias = propriasNaoAcompanhadas();

	private final Account abertura = saldoInicial();

	private final List<Account> accounts = new ArrayList<>(List.of(corrente, poupanca, mercado, lazer, futebol, cinema,
			salario, rendimentos, A_CLASSIFICAR, proprias, abertura));

	private static LocalDate day(int day) {
		return AUGUST.atDay(day);
	}

	private Transaction spent(String amount, Account category, int day) {
		return umaPendente(corrente, valor(amount).negate().toPlainString(), day(day))
			.classify(category, ClassificationSource.MANUAL);
	}

	private Transaction received(String amount, Account category, int day) {
		return umaPendente(corrente, amount, day(day)).classify(category, ClassificationSource.AUTO);
	}

	private MonthSummary summary(Transaction... txs) {
		return MonthSummary.of(AUGUST, List.of(txs), accounts, Map.of());
	}

	@Test
	void spendingInASubcategoryCountsInItsParentAndTheParentIsTheSumOfItsParts() {
		MonthSummary summary = summary(spent("55.00", futebol, 3), spent("55.00", futebol, 10),
				spent("30.00", cinema, 12), spent("20.00", lazer, 15), spent("87.40", mercado, 5));

		assertThat(summary.spending()).extracting(CategoryGroup::accountId, group -> group.totals().total())
			.containsExactly(tuple(lazer.id(), valor("160.00")), tuple(mercado.id(), valor("87.40")));
		CategoryGroup lazerGroup = summary.spending().getFirst();
		assertThat(lazerGroup.parts()).extracting(Part::accountId, part -> part.totals().total())
			.containsExactly(tuple(futebol.id(), valor("110.00")), tuple(cinema.id(), valor("30.00")),
					tuple(null, valor("20.00")));
		assertThat(lazerGroup.parts().getFirst().lines()).hasSize(2);
		assertThat(summary.spent().total()).isEqualTo(valor("247.40"));
	}

	@Test
	void aRefundInASpendingCategoryReducesItsSpending() {
		Transaction refund = umaPendente(corrente, "40.00", day(20)).classify(mercado, ClassificationSource.MANUAL);

		MonthSummary summary = summary(spent("100.00", mercado, 5), refund);

		assertThat(summary.spending()).singleElement()
			.satisfies(group -> assertThat(group.totals().total()).isEqualTo(valor("60.00")));
		assertThat(summary.spending().getFirst().parts().getFirst().lines()).extracting(MonthLine::amount)
			.containsExactlyInAnyOrder(valor("100.00"), valor("-40.00"));
		assertThat(summary.income()).isEqualTo(valor("0.00"));
	}

	@Test
	void anExtraordinarySpendingCountsInTheTotalButNotInTheDayToDay() {
		Transaction bateria = spent("9459.00", lazer, 8).withExtraordinary(true);

		MonthSummary summary = summary(bateria, spent("87.40", mercado, 5));

		assertThat(summary.spent().total()).isEqualTo(valor("9546.40"));
		assertThat(summary.spent().dayToDay()).isEqualTo(valor("87.40"));
		assertThat(summary.spending().getFirst().totals().dayToDay()).isEqualTo(valor("0.00"));
		assertThat(summary.spending().getFirst().parts().getFirst().lines().getFirst().extraordinary()).isTrue();
	}

	@Test
	void incomeGoesByIncomeCategoryAndWhatIsLeftIsIncomeMinusSpending() {
		MonthSummary summary = summary(received("4100.00", salario, 5), received("0.57", rendimentos, 1),
				received("0.60", rendimentos, 2), spent("87.40", mercado, 5));

		assertThat(summary.incomes()).extracting(CategoryGroup::accountId, group -> group.totals().total())
			.containsExactly(tuple(salario.id(), valor("4100.00")), tuple(rendimentos.id(), valor("1.17")));
		assertThat(summary.income()).isEqualTo(valor("4101.17"));
		assertThat(summary.left()).isEqualTo(valor("4013.77"));
	}

	@Test
	void pendingOutflowIsUncategorizedAndPendingInflowStaysOutUntilReviewed() {
		MonthSummary summary = summary(umaPendente(corrente, "-30.00", day(3)), umaPendente(corrente, "-12.00", day(4)),
				umaPendente(corrente, "40.00", day(6)), spent("50.00", mercado, 2));

		assertThat(summary.pendingCount()).isEqualTo(3);
		assertThat(summary.spending()).extracting(CategoryGroup::accountId).containsExactly(mercado.id(), null);
		assertThat(summary.spending().getLast().totals().total()).isEqualTo(valor("42.00"));
		assertThat(summary.spending().getLast().parts().getFirst().lines()).hasSize(2);
		assertThat(summary.income()).isEqualTo(valor("0.00"));
	}

	@Test
	void uncategorizedComesLastEvenWhenItIsTheLargest() {
		MonthSummary summary = summary(umaPendente(corrente, "-300.00", day(3)), spent("50.00", mercado, 2));

		assertThat(summary.spending()).extracting(CategoryGroup::accountId).containsExactly(mercado.id(), null);
	}

	@Test
	void transfersReversalsAndAdjustmentsStayOut() {
		Transaction toSelf = umaPendente(corrente, "-500.00", day(3)).classify(proprias, ClassificationSource.MANUAL);
		Transaction transfer = umaPendente(corrente, "-200.00", day(4))
			.join(umaPendente(poupanca, "200.00", day(4)), ClassificationSource.MANUAL);
		Transaction reversal = umaPendente(corrente, "-22.57", day(5))
			.join(umaPendente(corrente, "22.57", day(7)), ClassificationSource.AUTO);
		Transaction opening = new Transaction(77L, day(1),
				List.of(umFato(corrente, "1234.56", day(1)),
						Entry.counter(abertura.ref(), valor("-1234.56"), day(1), EntryStatus.POSTED)),
				null, null, false, ClassificationSource.AUTO);

		MonthSummary summary = summary(toSelf, transfer, reversal, opening);

		assertThat(summary.spending()).isEmpty();
		assertThat(summary.incomes()).isEmpty();
		assertThat(summary.pendingCount()).isZero();
		assertThat(summary.spent().total()).isEqualTo(valor("0.00"));
	}

	@Test
	void aSplitTransactionCountsEachPartInItsCategoryAndTheTransferPartStaysOut() {
		Transaction split = umaPendente(corrente, "-150.00", day(9))
			.split(List.of(new Allocation(mercado, valor("100.00")), new Allocation(lazer, valor("30.00")),
					new Allocation(poupanca, valor("20.00"))), ClassificationSource.MANUAL);

		MonthSummary summary = summary(split);

		assertThat(summary.spending()).extracting(CategoryGroup::accountId, group -> group.totals().total())
			.containsExactly(tuple(mercado.id(), valor("100.00")), tuple(lazer.id(), valor("30.00")));
		assertThat(summary.spent().total()).isEqualTo(valor("130.00"));
	}

	@Test
	void aRemovedEntryDoesNotCount() {
		Transaction tx = spent("80.00", mercado, 5);
		Transaction removed = tx.reviseFact(tx.facts().getFirst().id(),
				umFato(corrente, "-80.00", day(5), EntryStatus.REMOVED), A_CLASSIFICAR);
		Transaction pending = umaPendente(corrente, "-10.00", day(6));
		Transaction removedPending = pending.reviseFact(pending.facts().getFirst().id(),
				umFato(corrente, "-10.00", day(6), EntryStatus.REMOVED), A_CLASSIFICAR);

		MonthSummary summary = summary(removed, removedPending);

		assertThat(summary.spending()).isEmpty();
		assertThat(summary.pendingCount()).isZero();
	}

	@Test
	void aPendingEntryCountsAndIsMarkedAsProvisional() {
		Transaction provisional = umaPendente(umFato(corrente, "-45.00", day(30), EntryStatus.PENDING))
			.classify(mercado, ClassificationSource.MANUAL);

		MonthSummary summary = summary(provisional, spent("10.00", mercado, 3));

		assertThat(summary.spent().total()).isEqualTo(valor("55.00"));
		assertThat(summary.provisionalCount()).isEqualTo(1);
		assertThat(summary.spending().getFirst().parts().getFirst().lines())
			.extracting(MonthLine::transactionId, MonthLine::provisional)
			.contains(tuple(provisional.id(), true));
	}

	@Test
	void anArchivedCategoryStillShows() {
		Account antiga = umaCategoria("Antiga");
		Transaction tx = spent("12.00", antiga, 3);
		accounts.add(antiga.archive());

		MonthSummary summary = summary(tx);

		assertThat(summary.spending()).extracting(CategoryGroup::accountId).containsExactly(antiga.id());
	}

	@Test
	void theMonthIsByTheOperationDateAndTheLinesCarryTheNames() {
		Transaction july = umaPendente(umFato(corrente, "-60.00", day(1))).classify(mercado, ClassificationSource.MANUAL);
		Transaction lastDayOfJuly = new Transaction(july.id(), LocalDate.of(2026, 7, 31), july.entries(), null, null,
				false, ClassificationSource.MANUAL);
		Transaction august = spent("25.00", mercado, 31);

		MonthSummary summary = MonthSummary.of(AUGUST, List.of(lastDayOfJuly, august), accounts,
				Map.of(august.id(), "Zaffari"));

		assertThat(summary.spent().total()).isEqualTo(valor("25.00"));
		assertThat(summary.spending().getFirst().parts().getFirst().lines())
			.extracting(MonthLine::name, MonthLine::date)
			.containsExactly(tuple("Zaffari", day(31)));
	}

	@Test
	void aLineCarriesTheNoteAndTheChannelOfTheFact() {
		Transaction noted = spent("80.00", mercado, 4).withNote("churrasco");

		assertThat(summary(noted).spending().getFirst().parts().getFirst().lines())
			.extracting(MonthLine::note, MonthLine::channel)
			.containsExactly(tuple("churrasco", Channel.PIX));
	}

	@Test
	void anEmptyMonthHasZeros() {
		MonthSummary summary = summary();

		assertThat(summary.spent()).isEqualTo(Totals.ZERO);
		assertThat(summary.income()).isEqualTo(valor("0.00"));
		assertThat(summary.left()).isEqualTo(valor("0.00"));
		assertThat(summary.spending()).isEmpty();
	}

	@Test
	void transactionsOfOtherMonthsAreIgnored() {
		Transaction july = umaPendente(corrente, "-10.00", LocalDate.of(2026, 7, 31)).classify(mercado,
				ClassificationSource.MANUAL);

		MonthSummary summary = summary(july, spent("20.00", mercado, 1));

		assertThat(summary.spent().total()).isEqualTo(valor("20.00"));
		assertThat(summary.spending().getFirst().parts().getFirst().lines()).hasSize(1);
	}

	@Test
	void theNameIsTheResolvedOneThenTheTitleThenTheCounterpartyThenTheDescription() {
		Transaction plain = spent("10.00", mercado, 3);
		Transaction titled = plain.withTitle("Compras");

		assertThat(MonthSummary.nameOf(plain, Map.of(plain.id(), "Resolvido"))).isEqualTo("Resolvido");
		assertThat(MonthSummary.nameOf(titled, Map.of())).isEqualTo("Compras");
		assertThat(MonthSummary.nameOf(plain, Map.of())).isEqualTo(plain.facts().getFirst().description());
		assertThat(MonthSummary.nameOf(plain, Map.of(plain.id() + 1, "Outro"))).isEqualTo(
				plain.facts().getFirst().description());
	}

	@Test
	void theLinesOfAPartComeInDateOrder() {
		MonthSummary summary = summary(spent("10.00", mercado, 20), spent("10.00", mercado, 2),
				spent("10.00", mercado, 11));

		assertThat(summary.spending().getFirst().parts().getFirst().lines()).extracting(MonthLine::date)
			.containsExactly(day(2), day(11), day(20));
	}

	@Test
	void theNameFallsBackToTheCounterpartyBeforeTheDescription() {
		Transaction withCounterparty = new Transaction(77L, day(4),
				List.of(Entry.fact(corrente, valor("-10.00"), day(4), EntryStatus.POSTED, Channel.PIX, "PIX ENVIADO",
						new dev.financas.ledger.domain.transaction.ReportedCounterparty("Padaria", null, null, null)),
						Entry.counter(mercado.ref(), valor("10.00"), day(4), EntryStatus.POSTED)),
				null, null, false, ClassificationSource.MANUAL);

		assertThat(MonthSummary.nameOf(withCounterparty, Map.of())).isEqualTo("Padaria");
	}

	@Test
	void thePartsOfACategoryComeFromTheBiggestTotal() {
		MonthSummary summary = summary(spent("10.00", futebol, 3), spent("100.00", lazer, 4));
		assertThat(summary.spending().getFirst().parts()).extracting(Part::accountId).containsExactly(null, futebol.id());
	}
}
