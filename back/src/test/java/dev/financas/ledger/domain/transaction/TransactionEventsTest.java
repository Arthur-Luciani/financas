package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;

/** Os eventos da transação (ADR-0045): {@code ExpenseRecorded} na passagem de "não é gasto" a "é gasto confirmado". */
class TransactionEventsTest {

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account mercado = umaCategoria("Mercado");

	private final Account outra = umaCategoria("Lazer");

	private final Account salario = umaCategoriaDeReceita("Salário");

	private static List<ExpenseRecorded> expenses(Transaction tx) {
		return tx.events().stream().filter(ExpenseRecorded.class::isInstance).map(ExpenseRecorded.class::cast).toList();
	}

	@Test
	void aNewConfirmedOutflowRaisesOneEventWithTheDataAndTheAmount() {
		Transaction tx = umaPendente(corrente, "-87.40");

		assertThat(expenses(tx)).containsExactly(new ExpenseRecorded(null, DIA, valor("87.40")));
		assertThat(tx.isConfirmedExpense()).isTrue();
	}

	@Test
	void aNewIncomeRaisesNothing() {
		assertThat(umaPendente(corrente, "87.40").events()).isEmpty();
	}

	@Test
	void anOutflowStillPendingAuthorizationRaisesNothingAndConfirmingItRaises() {
		Entry pending = umFato(corrente, "-30.00", DIA, EntryStatus.PENDING);
		Transaction tx = umaPendente(pending);

		assertThat(tx.events()).isEmpty();
		assertThat(tx.isConfirmedExpense()).isFalse();

		Transaction confirmed = tx.reviseFact(pending.id(), umFato(corrente, "-30.00", DIA, EntryStatus.POSTED), A_CLASSIFICAR);

		assertThat(expenses(confirmed)).hasSize(1);
		assertThat(confirmed.isConfirmedExpense()).isTrue();
	}

	@Test
	void classifyingAsAnExpenseCategoryDoesNotRaiseAgainWhenItWasAlreadyAnOutflowToClassify() {
		Transaction tx = Transaction.pending(DIA, umFato(corrente, "-50.00", DIA), A_CLASSIFICAR).withId(1L);

		Transaction classified = tx.classify(mercado, ClassificationSource.MANUAL);

		assertThat(expenses(classified)).hasSize(1);
	}

	@Test
	void anExpenseReclassifiedFromOneCategoryToAnotherDoesNotRaise() {
		Transaction loaded = new Transaction(1L, DIA, umaPendente(corrente, "-50.00").entries(), null, null, false, null)
			.classify(mercado, ClassificationSource.MANUAL);

		Transaction other = loaded.classify(outra, ClassificationSource.MANUAL);

		assertThat(other.events()).isEmpty();
	}

	@Test
	void aTransferClassifiedAsAnExpenseRaises() {
		Transaction transfer = new Transaction(1L, DIA, umaPendente(corrente, "-50.00").entries(), null, null, false, null)
			.classify(poupanca, ClassificationSource.MANUAL);
		assertThat(transfer.isConfirmedExpense()).isFalse();

		Transaction expense = transfer.classify(mercado, ClassificationSource.MANUAL);

		assertThat(expenses(expense)).hasSize(1);
	}

	@Test
	void anIncomeAndATransferAndAnInflowToClassifyAreNotExpenses() {
		Transaction income = umaPendente(corrente, "100.00").classify(salario, ClassificationSource.AUTO);
		Transaction transfer = umaPendente(corrente, "-100.00").classify(poupanca, ClassificationSource.MANUAL);

		assertThat(income.isConfirmedExpense()).isFalse();
		assertThat(transfer.isConfirmedExpense()).isFalse();
		assertThat(umaPendente(corrente, "100.00").isConfirmedExpense()).isFalse();
	}

	@Test
	void anExpenseGoingBackToToClassifyIsStillAnExpenseSoRaisesNothing() {
		Transaction loaded = new Transaction(1L, DIA, umaPendente(corrente, "-50.00").entries(), null, null, false, null)
			.classify(mercado, ClassificationSource.RULE);

		assertThat(loaded.unclassify(A_CLASSIFICAR).events()).isEmpty();
	}

	@Test
	void aTransferReleasedToClassifyBecomesAnOutflowToClassifyAndRaises() {
		Transaction transfer = new Transaction(1L, DIA, umaPendente(corrente, "-50.00").entries(), null, null, false, null)
			.classify(poupanca, ClassificationSource.MANUAL);

		assertThat(expenses(transfer.release(A_CLASSIFICAR))).hasSize(1);
	}

	@Test
	void separatingAJoinedTransferRaisesForTheOutflowOnly() {
		Entry first = umFato(corrente, "-20.00", DIA);
		Entry second = umFato(poupanca, "20.00", DIA);
		Transaction joined = umaPendente(first).join(umaPendente(second), ClassificationSource.MANUAL);
		assertThat(joined.isConfirmedExpense()).isFalse();

		List<Transaction> parts = joined.separate(A_CLASSIFICAR);

		assertThat(parts.stream().mapToInt(part -> expenses(part).size()).sum()).isEqualTo(1);
	}

	@Test
	void theOtherDecisionsKeepTheEventsAndTheEqualsIgnoresThem() {
		Transaction tx = umaPendente(corrente, "-87.40");

		Transaction named = tx.withTitle("Padaria").withNote("pão").withExtraordinary(true).withId(9L);

		assertThat(named.events()).isEqualTo(tx.events());
		Transaction same = new Transaction(9L, tx.date(), tx.entries(), "Padaria", "pão", true, null);
		assertThat(named).isEqualTo(same).hasSameHashCodeAs(same);
		assertThat(named.events()).isNotEmpty();
		assertThat(same.events()).isEmpty();
	}

	@Test
	void theEventGetsTheIdOfTheSavedTransaction() {
		ExpenseRecorded raised = expenses(umaPendente(corrente, "-87.40")).getFirst();

		assertThat(raised.withAggregateId(42L)).isEqualTo(new ExpenseRecorded(42L, DIA, valor("87.40")));
	}
}
