package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import dev.financas.ledger.domain.account.Account;

/**
 * Invariante (ADR-0045): para qualquer sequência de classificar, voltar a "A classificar" e reclassificar, a transação
 * dispara no máximo um {@code ExpenseRecorded} por passagem de "não é gasto" a "é gasto confirmado" (nunca por mudança).
 */
class TransactionEventsPropertyTest {

	private static final Account CORRENTE = umaCorrente();

	private static final Account POUPANCA = umaPoupanca();

	private static final Account MERCADO = umaCategoria("Mercado");

	private static final Account LAZER = umaCategoria("Lazer");

	enum Step {
		EXPENSE_A, EXPENSE_B, TRANSFER, BACK
	}

	@Property
	void oneEventPerPassageToExpense(@ForAll("steps") List<Step> steps) {
		Transaction tx = new Transaction(1L, DIA,
				Transaction.pending(DIA, umFato(CORRENTE, "-50.00", DIA), A_CLASSIFICAR).entries(), null, null, false,
				null);
		int passages = 0;
		for (Step step : steps) {
			boolean was = tx.isConfirmedExpense();
			int events = tx.events().size();
			tx = switch (step) {
				case EXPENSE_A -> tx.classify(MERCADO, ClassificationSource.MANUAL);
				case EXPENSE_B -> tx.classify(LAZER, ClassificationSource.MANUAL);
				case TRANSFER -> tx.classify(POUPANCA, ClassificationSource.MANUAL);
				case BACK -> tx.release(A_CLASSIFICAR);
			};
			boolean is = tx.isConfirmedExpense();
			int raised = tx.events().size() - events;
			assertThat(raised).isEqualTo(!was && is ? 1 : 0);
			passages += raised;
		}
		assertThat(tx.events()).hasSize(passages);
	}

	@Provide
	Arbitrary<List<Step>> steps() {
		return Arbitraries.of(Step.values()).list().ofMaxSize(12);
	}
}
