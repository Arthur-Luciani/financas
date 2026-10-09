package dev.financas.classification.domain.classifier;

import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.nome;
import static dev.financas.classification.domain.Fatos.pendente;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.NaturePart;
import dev.financas.ledger.domain.transaction.Transaction;

class RefundPairsTest {

	private final Plano plano = new Plano();

	private final Classifier classifier = Classifier.of(Payees.none(), List.of(), plano.contas());

	private Transaction devolvido(Account conta, String valor, String nome, int dia) {
		return pendente(fato(conta, valor, DIA.withDayOfMonth(dia), Channel.REVERSAL, "PIX DEVOLVIDO", nome(nome)));
	}

	private Transaction enviado(String valor, String nome, int dia) {
		return pix(plano.corrente, "-" + valor, nome, DIA.withDayOfMonth(dia));
	}

	@Test
	void theReversalPairsWithTheMostRecentOutflowOfTheSameValueAndCounterpartyUpToItsDate() {
		Transaction older = enviado("22.57", "Loja", 1);
		Transaction original = enviado("22.57", "LOJA", 5);
		Transaction later = enviado("22.57", "Loja", 9);
		Transaction refund = devolvido(plano.corrente, "22.57", "Loja", 7);

		List<RefundPair> pairs = RefundPairs.find(List.of(refund), List.of(older, original, later, refund), classifier);

		assertThat(pairs).containsExactly(new RefundPair(original, refund));
	}

	@Test
	void theJoinedReversalHasBothFactsAndNoCounter() {
		Transaction original = enviado("22.57", "Loja", 5);
		Transaction refund = devolvido(plano.corrente, "22.57", "Loja", 7);

		Transaction joined = new RefundPair(original, refund).joined(plano.aClassificar);

		assertThat(joined.id()).isEqualTo(refund.id());
		assertThat(joined.date()).isEqualTo(original.date());
		assertThat(joined.facts()).containsExactlyInAnyOrder(original.facts().getFirst(), refund.facts().getFirst());
		assertThat(joined.counters()).isEmpty();
		assertThat(joined.source()).isEqualTo(ClassificationSource.AUTO);
		assertThat(joined.natures()).extracting(NaturePart::nature).containsExactly(Nature.REVERSAL);
	}

	@Test
	void anOriginalAlreadyClassifiedByTheAppIsAlsoPaired() {
		Transaction original = enviado("55.00", "Loja", 5).classify(plano.esporte, ClassificationSource.RULE);
		Transaction refund = devolvido(plano.corrente, "55.00", "Loja", 7);

		List<RefundPair> pairs = RefundPairs.find(List.of(refund), List.of(original, refund), classifier);

		assertThat(pairs).singleElement().satisfies(pair -> assertThat(pair.joined(plano.aClassificar).counters()).isEmpty());
	}

	@Test
	void aManualOriginalIsLeftForTheUserToJoin() {
		Transaction original = enviado("55.00", "Loja", 5).classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction refund = devolvido(plano.corrente, "55.00", "Loja", 7);

		assertThat(RefundPairs.find(List.of(refund), List.of(original, refund), classifier)).isEmpty();
	}

	@Test
	void anotherValueAccountOrCounterpartyIsNotThePair() {
		Transaction refund = devolvido(plano.corrente, "22.57", "Loja", 7);
		List<Transaction> others = List.of(enviado("22.58", "Loja", 5), enviado("22.57", "Outra loja", 5),
				pix(plano.poupanca, "-22.57", "Loja", DIA.withDayOfMonth(5)), refund);

		assertThat(RefundPairs.find(List.of(refund), others, classifier)).isEmpty();
	}

	@Test
	void theSamePayeeUnderAnotherNameIsTheSameCounterparty() {
		Payee loja = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA"), PayeeIdentifier.name("LOJA SA")), null, null,
				false);
		Classifier withPayee = Classifier.of(new Payees(List.of(loja)), List.of(), plano.contas());
		Transaction original = enviado("22.57", "Loja SA", 5);
		Transaction refund = devolvido(plano.corrente, "22.57", "Loja", 7);

		assertThat(RefundPairs.find(List.of(refund), List.of(original, refund), withPayee)).hasSize(1);
	}

	@Test
	void withoutTheReversalChannelThereIsNoAutomaticPair() {
		Transaction original = enviado("22.57", "Loja", 5);
		Transaction back = pix(plano.corrente, "22.57", "Loja", DIA.withDayOfMonth(7));

		assertThat(RefundPairs.find(List.of(back), List.of(original, back), classifier)).isEmpty();
	}

	@Test
	void eachOriginalPairsOnce() {
		Transaction first = enviado("10.00", "Loja", 3);
		Transaction second = enviado("10.00", "Loja", 4);
		Transaction refund1 = devolvido(plano.corrente, "10.00", "Loja", 6);
		Transaction refund2 = devolvido(plano.corrente, "10.00", "Loja", 6);

		List<RefundPair> pairs = RefundPairs.find(List.of(refund1, refund2), List.of(first, second, refund1, refund2),
				classifier);

		assertThat(pairs).containsExactly(new RefundPair(second, refund1), new RefundPair(first, refund2));
	}

	@Test
	void withoutACounterpartyThereIsNoPair() {
		Transaction original = pendente(fato(plano.corrente, "-5.00", DIA.withDayOfMonth(5), Channel.PIX, "PIX", null));
		Transaction refund = pendente(
				fato(plano.corrente, "5.00", DIA.withDayOfMonth(7), Channel.REVERSAL, "PIX DEVOLVIDO", null));

		assertThat(RefundPairs.find(List.of(refund), List.of(original, refund), classifier)).isEmpty();
	}
}
