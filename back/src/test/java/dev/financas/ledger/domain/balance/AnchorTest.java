package dev.financas.ledger.domain.balance;

import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaCorrenteDesde;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.NaturePart;
import dev.financas.ledger.domain.transaction.Transaction;

/** Âncoras de saldo: conferência, cobertura e saldo de abertura (ADR-0014, item 8). */
class AnchorTest {

	private static LocalDate day(int day) {
		return LocalDate.of(2026, 8, day);
	}

	/** sem data de início: a abertura fica no primeiro lançamento */
	private final Account corrente = umaCorrenteDesde(null);

	private final Account opening = saldoInicial();

	private final List<Transaction> august = List.of(umaPendente(corrente, "1000.00", day(1)),
			umaPendente(corrente, "-87.40", day(5)), umaPendente(corrente, "-12.60", day(10)));

	private BalanceAssertion anchor(int day, String balance) {
		return new BalanceAssertion(corrente.id(), day(day), valor(balance), null);
	}

	private BalanceCheck check(int day, boolean matches) {
		BalanceAssertion assertion = anchor(day, "100.00");
		return new BalanceCheck(assertion, matches ? valor("100.00") : valor("90.00"));
	}

	@Test
	void checkComparesComputedAndReported() {
		BalanceCheck ok = BalanceCheck.of(anchor(5, "912.60"), august);
		BalanceCheck off = BalanceCheck.of(anchor(10, "910.00"), august);

		assertThat(ok.matches()).isTrue();
		assertThat(ok.difference()).isEqualTo(valor("0.00"));
		assertThat(off.matches()).isFalse();
		assertThat(off.computed()).isEqualTo(valor("900.00"));
		assertThat(off.difference()).isEqualTo(valor("10.00"));
	}

	@Test
	void checkUsesThePostedBalance() {
		List<Transaction> txs = new ArrayList<>(august);
		txs.add(umaPendente(umFato(corrente, "-50.00", day(10),
				EntryStatus.PENDING)));

		assertThat(BalanceCheck.of(anchor(10, "900.00"), txs).matches()).isTrue();
	}

	@Test
	void consecutiveMatchingAnchorsCoverTheInterval() {
		assertThat(Coverage.of(List.of(check(1, true), check(10, true), check(20, true))))
			.containsExactly(new DateRange(day(1), day(20)));
	}

	@Test
	void anAnchorThatDoesNotMatchBreaksTheCoverage() {
		assertThat(Coverage.of(List.of(check(1, true), check(10, false), check(20, true))))
			.containsExactly(new DateRange(day(1), day(1)), new DateRange(day(20), day(20)));
		assertThat(Coverage.of(List.of(check(1, true), check(5, true), check(10, false), check(20, true),
				check(25, true))))
			.containsExactly(new DateRange(day(1), day(5)), new DateRange(day(20), day(25)));
	}

	@Test
	void coverageSortsTheAnchors() {
		assertThat(Coverage.of(List.of(check(20, true), check(1, true))))
			.containsExactly(new DateRange(day(1), day(20)));
	}

	@Test
	void noMatchingAnchorNoCoverage() {
		assertThat(Coverage.of(List.of())).isEmpty();
		assertThat(Coverage.of(List.of(check(1, false), check(2, false)))).isEmpty();
	}

	@Test
	void theOpeningMakesTheFirstMatchingAnchorCoverFromTheStartOfTheData() {
		assertThat(Coverage.of(List.of(check(10, true), check(20, true)), day(1)))
			.containsExactly(new DateRange(day(1), day(20)));
		assertThat(Coverage.of(List.of(check(10, true), check(15, false), check(20, true)), day(1)))
			.containsExactly(new DateRange(day(1), day(10)), new DateRange(day(20), day(20)));
	}

	@Test
	void theStartOfTheDataDoesNotCoverAFirstAnchorThatDoesNotMatch() {
		assertThat(Coverage.of(List.of(check(10, false), check(20, true)), day(1)))
			.containsExactly(new DateRange(day(20), day(20)));
	}

	@Test
	void theStartOfTheDataAfterTheFirstAnchorChangesNothing() {
		assertThat(Coverage.of(List.of(check(10, true)), day(12))).containsExactly(new DateRange(day(10), day(10)));
		assertThat(Coverage.of(List.of(check(10, true)), null)).containsExactly(new DateRange(day(10), day(10)));
		assertThat(Coverage.of(List.of(), day(1))).isEmpty();
	}

	@Test
	void theStartOfTheDataIsTheFirstEntryThatWasNotRemoved() {
		Transaction july = umaPendente(corrente, "-5.00", LocalDate.of(2026, 7, 20));
		Entry fact = july.facts().getFirst();
		Transaction removed = july.reviseFact(fact.id(),
				umFato(corrente, "-5.00", LocalDate.of(2026, 7, 20), EntryStatus.REMOVED), A_CLASSIFICAR);
		List<Transaction> txs = new ArrayList<>(august);

		txs.add(removed);
		assertThat(Coverage.startOfData(corrente.id(), txs)).isEqualTo(day(1));
		txs.set(txs.size() - 1, july);
		assertThat(Coverage.startOfData(corrente.id(), txs)).isEqualTo(LocalDate.of(2026, 7, 20));
		assertThat(Coverage.startOfData(corrente.id() + 1, txs)).isNull();
	}

	@Test
	void coverageIsPerAccount() {
		BalanceCheck other = new BalanceCheck(new BalanceAssertion(corrente.id() + 1, day(2), valor("1.00"), null),
				valor("1.00"));
		assertThatThrownBy(() -> Coverage.of(List.of(check(1, true), other)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void openingBalanceMakesTheLatestAnchorMatch() {
		BalanceAssertion today = anchor(31, "2134.56");

		Transaction tx = OpeningBalance.forAnchor(corrente, today, august, opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(1));
		assertThat(tx.entries()).extracting(entry -> entry.account().id(), Entry::amount)
			.containsExactlyInAnyOrder(tuple(corrente.id(), valor("1234.56")),
					tuple(opening.id(), valor("-1234.56")));
		assertThat(tx.natures()).extracting(NaturePart::nature).containsOnly(Nature.ADJUSTMENT);
		assertThat(tx.source()).isEqualTo(ClassificationSource.AUTO);

		List<Transaction> withOpening = new ArrayList<>(august);
		withOpening.add(tx);
		assertThat(BalanceCheck.of(today, withOpening).matches()).isTrue();
		assertThat(Balance.of(corrente.id(), withOpening, day(1), BalanceMode.POSTED)).isEqualTo(valor("2234.56"));
	}

	@Test
	void theOpeningIsOnTheDayTheAccountStartsWhenItComesBeforeTheFirstEntry() {
		// o Cofre lê a conta desde 01/08 (o início do histórico), e o primeiro lançamento é do dia 3
		Account desde = umaCorrenteDesde(day(1));
		List<Transaction> txs = List.of(umaPendente(desde, "-87.40", day(3)), umaPendente(desde, "-12.60", day(10)));
		BalanceAssertion hoje = new BalanceAssertion(desde.id(), day(31), valor("900.00"), null);

		Transaction tx = OpeningBalance.forAnchor(desde, hoje, txs, opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(1));
		assertThat(tx.facts()).singleElement().satisfies(fact -> assertThat(fact.amount()).isEqualTo(valor("1000.00")));
	}

	@Test
	void anEntryBeforeTheStartStillDatesTheOpening() {
		Account desde = umaCorrenteDesde(day(5));
		List<Transaction> txs = List.of(umaPendente(desde, "-87.40", day(3)));

		Transaction tx = OpeningBalance.forAnchor(desde, new BalanceAssertion(desde.id(), day(31), valor("900.00"), null), txs,
				opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(3));
	}

	@Test
	void aStartAfterTheAnchorDoesNotMoveTheOpening() {
		Account desde = umaCorrenteDesde(day(31));

		Transaction tx = OpeningBalance.forAnchor(desde, new BalanceAssertion(desde.id(), day(20), valor("10.00"), null),
				List.of(), opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(20));
	}

	@Test
	void anchorBeforeTheEntriesIsTheOpeningItself() {
		BalanceAssertion start = new BalanceAssertion(corrente.id(), LocalDate.of(2026, 7, 31), valor("-35.10"), 7L);

		Transaction tx = OpeningBalance.forAnchor(corrente, start, august, opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(LocalDate.of(2026, 7, 31));
		assertThat(tx.facts()).singleElement().satisfies(fact -> assertThat(fact.amount()).isEqualTo(valor("-35.10")));
	}

	@Test
	void noOpeningWhenTheAnchorAlreadyMatches() {
		assertThat(OpeningBalance.forAnchor(corrente, anchor(31, "900.00"), august, opening)).isEmpty();
	}

	@Test
	void aTransactionClassifiedAsOpeningBalanceByTheUserStillCounts() {
		List<Transaction> txs = new ArrayList<>(august);
		txs.add(umaPendente(corrente, "-300.00", day(12)).classify(opening, ClassificationSource.MANUAL));

		assertThat(OpeningBalance.forAnchor(corrente, anchor(31, "600.00"), txs, opening)).isEmpty();
	}

	@Test
	void removedEntriesDoNotDateTheOpening() {
		List<Transaction> txs = new ArrayList<>(august);
		txs.add(umaPendente(umFato(corrente, "-5.00", LocalDate.of(2019, 1, 1), EntryStatus.REMOVED)));

		Transaction tx = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), txs, opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(1));
	}

	@Test
	void openingOfAClosedAccountIsNotAfterTheClosing() {
		Account closed = corrente.close(day(20));
		BalanceAssertion late = new BalanceAssertion(closed.id(), day(25), valor("10.00"), null);

		Transaction tx = OpeningBalance.forAnchor(closed, late, List.of(), opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(20));
	}

	@Test
	void otherAccountsDoNotMatter() {
		Account mercado = umaCategoria("Mercado");
		List<Transaction> txs = new ArrayList<>(august);
		txs.add(umaPendente(umaCorrente(), "-5.00", day(2)).classify(mercado, ClassificationSource.MANUAL));

		assertThat(OpeningBalance.forAnchor(corrente, anchor(31, "900.00"), txs, opening)).isEmpty();
	}

	@Test
	void theNewOpeningTakesThePlaceOfTheCurrentOne() {
		Transaction computed = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), august, opening).orElseThrow();
		Transaction current = new Transaction(70L, computed.date(),
				List.of(computed.facts().getFirst().withId(71L), computed.counters().getFirst().withId(72L)), null,
				null, false, ClassificationSource.AUTO);
		List<Transaction> earlier = new ArrayList<>(august);
		earlier.add(umaPendente(corrente, "-34.56", LocalDate.of(2026, 7, 28)));
		Transaction next = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), earlier, opening).orElseThrow();

		Transaction replaced = OpeningBalance.inPlaceOf(current, next);

		assertThat(replaced.id()).isEqualTo(70L);
		assertThat(replaced.date()).isEqualTo(LocalDate.of(2026, 7, 28));
		assertThat(replaced.entries()).extracting(Entry::id, Entry::amount, Entry::postedOn)
			.containsExactly(tuple(71L, valor("1269.12"), LocalDate.of(2026, 7, 28)),
					tuple(72L, valor("-1269.12"), LocalDate.of(2026, 7, 28)));
	}

	@Test
	void theOpeningDateLooksOnlyAtTheEntriesOfThatAccountThatAreNotRemoved() {
		List<Transaction> txs = new ArrayList<>(august);
		// outra conta, antes: não puxa a data da abertura
		txs.add(umaPendente(umaPoupanca(), "-5.00", LocalDate.of(2026, 7, 1)));
		Transaction removed = umaPendente(umFato(corrente, "-7.00", LocalDate.of(2026, 7, 2), EntryStatus.REMOVED));
		txs.add(removed);

		Transaction tx = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), txs, opening).orElseThrow();

		assertThat(tx.date()).isEqualTo(day(1));
	}

	@Test
	void onlyAnOpeningTakesThePlaceOfAnOpening() {
		Transaction opening = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), august, this.opening)
			.orElseThrow();
		Transaction notOpening = august.getFirst();

		assertThatThrownBy(() -> OpeningBalance.inPlaceOf(notOpening, opening))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> OpeningBalance.inPlaceOf(opening, notOpening))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void anOpeningIsRecognizedByItsShapeAndNotByTheAccountAlone() {
		Transaction auto = OpeningBalance.forAnchor(corrente, anchor(31, "2134.56"), august, opening).orElseThrow();
		Transaction byTheUser = umaPendente(corrente, "-300.00", day(12)).classify(opening, ClassificationSource.MANUAL);

		assertThat(OpeningBalance.isOpening(auto)).isTrue();
		assertThat(OpeningBalance.isOpening(byTheUser)).isFalse();
		assertThat(OpeningBalance.isOpening(august.getFirst())).isFalse();
	}

	@Test
	void openingNeedsTheOpeningBalanceAccountAndTheSameAccount() {
		assertThatThrownBy(() -> OpeningBalance.forAnchor(corrente, anchor(31, "1.00"), august, A_CLASSIFICAR))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> OpeningBalance.forAnchor(umaCorrente(), anchor(31, "1.00"), august, opening))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(opening.isSystem(SystemAccount.OPENING_BALANCE)).isTrue();
	}
}
