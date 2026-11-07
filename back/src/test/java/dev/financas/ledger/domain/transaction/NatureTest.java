package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.umDevedor;
import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umCartao;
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

/** A natureza sai das classes das contas (ADR-0014, item 5), nunca é guardada. */
class NatureTest {

	private final Account corrente = umaCorrente();

	private final Account mercado = umaCategoria("Mercado");

	private static NaturePart part(Nature nature, String amount) {
		return new NaturePart(nature, valor(amount));
	}

	@Test
	void assetToExpenseIsSpending() {
		Transaction tx = umaPendente(corrente, "-87.40").classify(mercado, ClassificationSource.MANUAL);
		assertThat(tx.natures()).containsExactly(part(Nature.EXPENSE, "87.40"));
	}

	@Test
	void aSplitBillCountsOnlyMyShareAsSpendingAndTheRestIsTransfer() {
		Transaction tx = umaPendente(corrente, "-90.00")
			.split(List.of(new Allocation(mercado, valor("30.00")), new Allocation(umDevedor("Ana e Bruno"), valor("60.00"))),
					ClassificationSource.MANUAL);
		assertThat(tx.natures()).containsExactlyInAnyOrder(part(Nature.EXPENSE, "30.00"),
				part(Nature.TRANSFER, "60.00"));
	}

	@Test
	void liabilityToExpenseIsSpending() {
		Transaction tx = umaPendente(umCartao(), "-120.00").classify(umaCategoria("Restaurantes"),
				ClassificationSource.MANUAL);
		assertThat(tx.natures()).containsExactly(part(Nature.EXPENSE, "120.00"));
	}

	@Test
	void incomeToAssetIsIncome() {
		Transaction tx = umaPendente(corrente, "4100.00").classify(umaCategoriaDeReceita("Receitas"),
				ClassificationSource.AUTO);
		assertThat(tx.natures()).containsExactly(part(Nature.INCOME, "4100.00"));
	}

	@Test
	void assetToAssetIsTransfer() {
		Transaction joined = umaPendente(corrente, "-500.00").join(umaPendente(umaPoupanca(), "500.00"),
				ClassificationSource.MANUAL);
		assertThat(joined.natures()).containsExactly(part(Nature.TRANSFER, "500.00"));

		Transaction toOwn = umaPendente(corrente, "-500.00").classify(propriasNaoAcompanhadas(),
				ClassificationSource.RULE);
		assertThat(toOwn.natures()).containsExactly(part(Nature.TRANSFER, "500.00"));
	}

	@Test
	void assetToLiabilityIsDebtPayment() {
		Account cartao = umCartao();
		Transaction joined = umaPendente(corrente, "-300.00").join(umaPendente(cartao, "300.00"),
				ClassificationSource.MANUAL);
		assertThat(joined.natures()).containsExactly(part(Nature.DEBT_PAYMENT, "300.00"));

		Transaction classified = umaPendente(corrente, "-300.00").classify(cartao, ClassificationSource.MANUAL);
		assertThat(classified.natures()).containsExactly(part(Nature.DEBT_PAYMENT, "300.00"));
	}

	@Test
	void moneyComingInOnAnExpenseIsARefund() {
		Transaction tx = umaPendente(corrente, "40.00").classify(mercado, ClassificationSource.MANUAL);
		assertThat(tx.natures()).containsExactly(part(Nature.REFUND, "40.00"));
	}

	@Test
	void sameAccountSummingZeroIsAReversal() {
		Transaction tx = umaPendente(corrente, "-22.57").join(umaPendente(corrente, "22.57"), ClassificationSource.AUTO);
		assertThat(tx.natures()).containsExactly(part(Nature.REVERSAL, "22.57"));
	}

	@Test
	void equityToAssetIsAnAdjustment() {
		Transaction tx = umaPendente(corrente, "1234.56").classify(saldoInicial(), ClassificationSource.AUTO);
		assertThat(tx.natures()).containsExactly(part(Nature.ADJUSTMENT, "1234.56"));
	}

	@Test
	void anythingAgainstSuspenseIsPending() {
		assertThat(umaPendente(corrente, "-10.00").natures()).containsExactly(part(Nature.PENDING, "10.00"));
		assertThat(umaPendente(corrente, "10.00").natures()).containsExactly(part(Nature.PENDING, "10.00"));
	}

	@Test
	void splitBetweenExpenseAndAssetGivesTheNatureOfEachPart() {
		Transaction tx = umaPendente(corrente, "-100.00").split(
				List.of(new Allocation(mercado, valor("60.00")), new Allocation(propriasNaoAcompanhadas(), valor("40.00"))),
				ClassificationSource.MANUAL);

		assertThat(tx.natures()).containsExactly(part(Nature.EXPENSE, "60.00"), part(Nature.TRANSFER, "40.00"));
	}

	@Test
	void partialReversalIsAReversalPlusTheSpendingThatStayed() {
		Transaction tx = new Transaction(1L, DIA,
				List.of(umFato(corrente, "-50.00", DIA), umFato(corrente, "20.00", DIA.plusDays(2)),
						Entry.counter(mercado.ref(), valor("30.00"), DIA, EntryStatus.POSTED)),
				null, null, false, ClassificationSource.MANUAL);

		assertThat(tx.natures()).containsExactly(part(Nature.EXPENSE, "30.00"), part(Nature.REVERSAL, "20.00"));
	}

	@Test
	void partialRefundAsAnExpenseCounterAbatesTheSpending() {
		Transaction purchase = umaPendente(corrente, "-50.00").classify(mercado, ClassificationSource.MANUAL);
		Transaction refund = umaPendente(corrente, "20.00").classify(mercado, ClassificationSource.MANUAL);

		assertThat(purchase.natures()).containsExactly(part(Nature.EXPENSE, "50.00"));
		assertThat(refund.natures()).containsExactly(part(Nature.REFUND, "20.00"));
	}

	@Test
	void removedEntriesHaveNoNature() {
		Transaction removed = umaPendente(umFato(corrente, "-87.40", DIA, EntryStatus.REMOVED))
			.classify(mercado, ClassificationSource.MANUAL);
		assertThat(removed.natures()).isEmpty();

		Transaction returned = umaPendente(corrente, "-22.57").join(
				umaPendente(umFato(corrente, "22.57", DIA, EntryStatus.REMOVED)), ClassificationSource.AUTO);
		assertThat(returned.natures()).isEmpty();
	}

	@Test
	void partlyPendingTransactionHasAPendingPart() {
		Transaction split = umaPendente(corrente, "-100.00").split(
				List.of(new Allocation(mercado, valor("60.00")), new Allocation(umaCategoria("Limpeza"), valor("40.00"))),
				ClassificationSource.MANUAL);
		Transaction revised = split.reviseFact(split.facts().getFirst().id(), umFato(corrente, "-110.00", DIA),
				A_CLASSIFICAR);

		assertThat(revised.natures()).containsExactly(part(Nature.EXPENSE, "60.00"), part(Nature.EXPENSE, "40.00"),
				part(Nature.PENDING, "10.00"));
	}

	@Test
	void liabilityToLiabilityIsATransferAndNotADebtPayment() {
		Account cartaoA = umCartao();
		Account cartaoB = umCartao();
		Transaction classified = umaPendente(cartaoA, "-120.00").classify(cartaoB, ClassificationSource.MANUAL);
		assertThat(classified.natures()).containsExactly(part(Nature.TRANSFER, "120.00"));

		Transaction joined = umaPendente(cartaoA, "-50.00").join(umaPendente(cartaoB, "50.00"),
				ClassificationSource.MANUAL);
		assertThat(joined.natures()).containsExactly(part(Nature.TRANSFER, "50.00"));
	}
}
