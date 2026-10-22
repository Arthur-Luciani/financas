package dev.financas.sources.domain.reconciliation;

import static dev.financas.sources.domain.Registros.DIA;
import static dev.financas.sources.domain.Registros.comContraparte;
import static dev.financas.sources.domain.Registros.comDescricao;
import static dev.financas.sources.domain.Registros.comProviderId;
import static dev.financas.sources.domain.Registros.comStatus;
import static dev.financas.sources.domain.Registros.comoOutra;
import static dev.financas.sources.domain.Registros.noLivro;
import static dev.financas.sources.domain.Registros.pendente;
import static dev.financas.sources.domain.Registros.umaDaFonte;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.sources.domain.reconciliation.Outcome.Created;
import dev.financas.sources.domain.reconciliation.Outcome.Removed;
import dev.financas.sources.domain.reconciliation.Outcome.Revised;
import dev.financas.sources.domain.reconciliation.Outcome.Unchanged;
import dev.financas.sources.domain.snapshot.SourceTransaction;

class ReconciliationTest {

	private static final Account CORRENTE = Contas.umaCorrente();

	private static final DateRange JANELA = new DateRange(DIA.minusDays(30), DIA.plusDays(10));

	@Test
	void aTransactionNeverSeenIsCreated() {
		SourceTransaction mercado = umaDaFonte("t1", "-87.40", DIA);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(), List.of(mercado), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Created(mercado));
	}

	@Test
	void theSameTransactionAgainChangesNothing() {
		SourceTransaction mercado = umaDaFonte("t1", "-87.40", DIA);
		LinkedFact noLivro = noLivro(CORRENTE, mercado);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(mercado), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Unchanged(noLivro.entryId(), mercado));
	}

	@Test
	void theSameIdWithOtherFactsRevisesTheEntry() {
		SourceTransaction antes = umaDaFonte("t1", "-87.40", DIA);
		LinkedFact noLivro = noLivro(CORRENTE, antes);
		SourceTransaction depois = comDescricao(comoOutra(antes, "t1", "-88.00", DIA), "MERCADO CENTRAL");

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(depois), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), depois));
	}

	@Test
	void aPendingThatIsPostedWithTheSameIdIsRevised() {
		SourceTransaction pendente = pendente(umaDaFonte("t1", "-87.40", DIA));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comStatus(pendente, EntryStatus.POSTED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(efetivada), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), efetivada));
	}

	@Test
	void aNewIdWithAKnownProviderIdRevisesTheKnownEntry() {
		SourceTransaction antes = comProviderId(pendente(umaDaFonte("t1", "-87.40", DIA)), "p1");
		LinkedFact noLivro = noLivro(CORRENTE, antes);
		SourceTransaction depois = comStatus(comoOutra(antes, "t2", "-87.40", DIA.plusDays(1)), EntryStatus.POSTED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(depois), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), depois));
	}

	@Test
	void aPendingThatDisappearedMatchesTheNewOneNearItWithTheSameCounterparty() {
		ReportedCounterparty padaria = new ReportedCounterparty("Padaria Pão Bom", "12345678000190", null, null);
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)), padaria);
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comStatus(comoOutra(pendente, "t2", "-20.15", DIA.plusDays(2)),
				EntryStatus.POSTED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(efetivada), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), efetivada));
	}

	@Test
	void aPendingMatchesTheNewOneWhenTheCounterpartyIsOnlyOnOneSide() {
		SourceTransaction pendente = pendente(umaDaFonte("t1", "-20.00", DIA));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comContraparte(
				comStatus(comoOutra(pendente, "t2", "-20.00", DIA.plusDays(1)), EntryStatus.POSTED),
				new ReportedCounterparty("Padaria", null, null, null));

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(efetivada), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), efetivada));
	}

	@Test
	void aPendingDoesNotMatchAnotherCounterparty() {
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)),
				new ReportedCounterparty("Padaria", "12345678000190", null, null));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction outra = comContraparte(comoOutra(pendente, "t2", "-20.00", DIA),
				new ReportedCounterparty("Padaria", "98765432000110", null, null));

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(outra), JANELA);

		assertThat(plan.outcomes()).containsExactlyInAnyOrder(new Created(outra),
				new Removed(noLivro.entryId(), false));
	}

	@Test
	void namesAreComparedWithoutCaseAccentsOrPunctuation() {
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)),
				new ReportedCounterparty("Padaria São João", null, null, null));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comContraparte(comoOutra(pendente, "t2", "-20.00", DIA),
				new ReportedCounterparty("PADARIA SAO  JOAO.", null, null, null));

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(efetivada), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), efetivada));
	}

	@Test
	void aPendingDoesNotMatchBeyondTheTolerance() {
		SourceTransaction pendente = pendente(umaDaFonte("t1", "-20.00", DIA));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction caro = comoOutra(pendente, "t2", "-21.01", DIA);
		SourceTransaction tarde = comoOutra(pendente, "t3", "-20.00", DIA.plusDays(6));
		SourceTransaction entrada = comoOutra(pendente, "t4", "20.00", DIA);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(caro, tarde, entrada), JANELA);

		assertThat(plan.outcomes()).containsExactlyInAnyOrder(new Created(caro), new Created(tarde),
				new Created(entrada), new Removed(noLivro.entryId(), false));
	}

	@Test
	void theToleranceIsOnePercentWhenThatIsMoreThanOneReal() {
		SourceTransaction pendente = pendente(umaDaFonte("t1", "-500.00", DIA));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comoOutra(pendente, "t2", "-505.00", DIA);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(efetivada), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(noLivro.entryId(), efetivada));
	}

	@Test
	void aPostedEntryIsNotMatchedByTheTolerance() {
		SourceTransaction efetivada = umaDaFonte("t1", "-20.00", DIA);
		LinkedFact noLivro = noLivro(CORRENTE, efetivada);
		SourceTransaction outra = comoOutra(efetivada, "t2", "-20.00", DIA);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(outra), JANELA);

		assertThat(plan.outcomes()).containsExactlyInAnyOrder(new Created(outra),
				new Removed(noLivro.entryId(), false));
	}

	@Test
	void withTwoCandidatesTheClosestPendingWins() {
		SourceTransaction longe = pendente(umaDaFonte("t1", "-20.00", DIA));
		SourceTransaction perto = pendente(umaDaFonte("t2", "-20.00", DIA.plusDays(2)));
		LinkedFact noLivroLonge = noLivro(CORRENTE, longe);
		LinkedFact noLivroPerto = noLivro(CORRENTE, perto);
		SourceTransaction efetivada = comStatus(comoOutra(perto, "t3", "-20.00", DIA.plusDays(3)), EntryStatus.POSTED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivroLonge, noLivroPerto), List.of(efetivada),
				JANELA);

		assertThat(plan.outcomes()).containsExactlyInAnyOrder(new Revised(noLivroPerto.entryId(), efetivada),
				new Removed(noLivroLonge.entryId(), false));
	}

	@Test
	void aKnownEntryInsideTheWindowThatDidNotComeIsRemoved() {
		LinkedFact noLivro = noLivro(CORRENTE, umaDaFonte("t1", "-87.40", DIA));

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Removed(noLivro.entryId(), false));
	}

	@Test
	void aKnownEntryOutsideTheWindowIsLeftAlone() {
		LinkedFact antiga = noLivro(CORRENTE, umaDaFonte("t1", "-87.40", JANELA.from().minusDays(1)));

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(antiga), List.of(), JANELA);

		assertThat(plan.outcomes()).isEmpty();
	}

	@Test
	void anEntryAlreadyRemovedIsNotRemovedAgain() {
		LinkedFact removida = comStatus(noLivro(CORRENTE, umaDaFonte("t1", "-87.40", DIA)), EntryStatus.REMOVED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(removida), List.of(), JANELA);

		assertThat(plan.outcomes()).isEmpty();
	}

	@Test
	void aRemovedEntryThatComesBackIsRevisedToTheStatusOfTheSource() {
		SourceTransaction mercado = umaDaFonte("t1", "-87.40", DIA);
		LinkedFact removida = comStatus(noLivro(CORRENTE, mercado), EntryStatus.REMOVED);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(removida), List.of(mercado), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Revised(removida.entryId(), mercado));
	}

	@Test
	void removingAFactOfAJoinedTransactionIsWarned() {
		LinkedFact juntada = noLivro(CORRENTE, umaDaFonte("t1", "-500.00", DIA), true);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(juntada), List.of(), JANELA);

		assertThat(plan.outcomes()).containsExactly(new Removed(juntada.entryId(), true));
		assertThat(plan.removedFromJoined()).containsExactly(juntada.entryId());
	}

	@Test
	void anEntryIsMatchedByOneTransactionOfTheSourceOnly() {
		SourceTransaction antes = comProviderId(umaDaFonte("t1", "-87.40", DIA), "p1");
		LinkedFact noLivro = noLivro(CORRENTE, antes);
		SourceTransaction repetida = comoOutra(antes, "t2", "-87.40", DIA);

		ReconciliationPlan plan = Reconciliation.reconcile(List.of(noLivro), List.of(antes, repetida), JANELA);

		assertThat(plan.outcomes()).containsExactlyInAnyOrder(new Unchanged(noLivro.entryId(), antes),
				new Created(repetida));
	}

	@Test
	void theLimitsOfTheToleranceAndOfTheDaysAreInclusive() {
		SourceTransaction pendente = pendente(umaDaFonte("t1", "-20.00", DIA));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction noLimite = comoOutra(pendente, "t2", "-21.00", DIA.plusDays(5));
		SourceTransaction dosDoisLados = comoOutra(pendente, "t3", "-19.00", DIA.minusDays(5));

		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(noLimite), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), noLimite));
		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(dosDoisLados), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), dosDoisLados));
	}

	@Test
	void theCounterpartyOnlyOnTheSideOfTheBookAlsoMatches() {
		ReportedCounterparty padaria = new ReportedCounterparty("Padaria", null, null, null);
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)), padaria);
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction efetivada = comoOutra(pendente, "t2", "-20.00", DIA);
		SourceTransaction semContraparte = comContraparte(efetivada, null);

		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(semContraparte), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), semContraparte));
	}

	@Test
	void documentsAreComparedByTheirDigitsAndWinOverTheNames() {
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)),
				new ReportedCounterparty("Padaria", "12.345.678/0001-90", null, null));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction mesmoDocumento = comContraparte(comoOutra(pendente, "t2", "-20.00", DIA),
				new ReportedCounterparty("Outro nome", "12345678000190", null, null));

		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(mesmoDocumento), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), mesmoDocumento));
	}

	@Test
	void differentNamesWithoutDocumentsDoNotMatchButADocumentOnOneSideFallsBackToTheNames() {
		SourceTransaction pendente = comContraparte(pendente(umaDaFonte("t1", "-20.00", DIA)),
				new ReportedCounterparty("Padaria", null, null, null));
		LinkedFact noLivro = noLivro(CORRENTE, pendente);
		SourceTransaction outroNome = comContraparte(comoOutra(pendente, "t2", "-20.00", DIA),
				new ReportedCounterparty("Açougue", null, null, null));
		SourceTransaction mesmoNomeComDocumento = comContraparte(comoOutra(pendente, "t3", "-20.00", DIA),
				new ReportedCounterparty("PADARIA", "12345678000190", null, null));
		SourceTransaction soComDocumento = comContraparte(comoOutra(pendente, "t4", "-20.00", DIA),
				new ReportedCounterparty(null, "12345678000190", null, null));

		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(outroNome), JANELA).outcomes())
			.containsExactlyInAnyOrder(new Created(outroNome), new Removed(noLivro.entryId(), false));
		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(mesmoNomeComDocumento), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), mesmoNomeComDocumento));
		assertThat(Reconciliation.reconcile(List.of(noLivro), List.of(soComDocumento), JANELA).outcomes())
			.containsExactly(new Revised(noLivro.entryId(), soComDocumento));
	}

	@Test
	void onTheSameDistanceTheClosestAmountWins() {
		SourceTransaction a = pendente(umaDaFonte("t1", "-20.00", DIA));
		SourceTransaction b = pendente(umaDaFonte("t2", "-20.50", DIA));
		LinkedFact noLivroA = noLivro(CORRENTE, a);
		LinkedFact noLivroB = noLivro(CORRENTE, b);
		SourceTransaction chegou = comoOutra(a, "t3", "-20.40", DIA);

		assertThat(Reconciliation.reconcile(List.of(noLivroA, noLivroB), List.of(chegou), JANELA).outcomes())
			.containsExactlyInAnyOrder(new Revised(noLivroB.entryId(), chegou), new Removed(noLivroA.entryId(), false));
	}

	@Test
	void onlyTheRemovedOnesOfJoinedTransactionsAreWarned() {
		ReconciliationPlan plan = new ReconciliationPlan(List.of(new Removed(1L, true), new Removed(2L, false),
				new Removed(3L, true)));

		assertThat(plan.removedFromJoined()).containsExactly(1L, 3L);
	}
}
