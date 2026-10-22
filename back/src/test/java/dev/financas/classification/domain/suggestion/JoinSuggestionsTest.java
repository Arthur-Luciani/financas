package dev.financas.classification.domain.suggestion;

import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.suggestion.JoinSuggestions.JoinSuggestion;
import dev.financas.classification.domain.suggestion.JoinSuggestions.Kind;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class JoinSuggestionsTest {

	private final Plano plano = new Plano();

	private final Classifier classifier = Classifier.of(Payees.none(), List.of(), plano.contas());

	@Test
	void oppositeValuesInTwoAccountsOfYoursAreATransfer() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));

		List<JoinSuggestion> suggestions = JoinSuggestions.find(List.of(out, in), classifier, Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.TRANSFER);
			assertThat(List.of(s.first(), s.second())).containsExactlyInAnyOrder(out, in);
			assertThat(s.first().join(s.second(), ClassificationSource.MANUAL).counters()).isEmpty();
		});
	}

	@Test
	void anInflowTheAppPutInIncomeCanBeTheOtherSideOfATransfer() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = classifier.apply(pix(plano.poupanca, "500.00", "Joaquim", DIA));
		assertThat(in.source()).isEqualTo(ClassificationSource.AUTO);

		assertThat(JoinSuggestions.find(List.of(out, in), classifier, Set.of())).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.TRANSFER);
			assertThat(s.first().join(s.second(), ClassificationSource.MANUAL).counters()).isEmpty();
		});
	}

	@Test
	void farApartOrDifferentValuesAreNot() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);

		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(9))),
				classifier, Set.of())).isEmpty();
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "499.00", "Joaquim", DIA)), classifier,
				Set.of())).isEmpty();
	}

	@Test
	void theOtherSideOfATransferAlreadyClassifiedArrives() {
		// "sou eu" com a poupança: a saída já é transferência para ela
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.poupanca,
				ClassificationSource.AUTO);
		Transaction arrived = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));

		List<JoinSuggestion> suggestions = JoinSuggestions.find(List.of(out, arrived), classifier, Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.ARRIVED);
			assertThat(s.first().join(s.second(), ClassificationSource.MANUAL).counters()).isEmpty();
		});
	}

	@Test
	void aRefundWithoutTheMarkInTheSameAccount() {
		Transaction out = pix(plano.corrente, "-22.57", "Loja", DIA);
		Transaction back = pix(plano.corrente, "22.57", "Loja", DIA.plusDays(12));

		assertThat(JoinSuggestions.find(List.of(out, back), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REVERSAL));
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.corrente, "22.57", "Outra", DIA.plusDays(2))),
				classifier, Set.of())).isEmpty();
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.minusDays(1))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void notTheSameThingIsRemembered() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);
		String signature = JoinSuggestions.signature(out, in);

		assertThat(JoinSuggestions.find(List.of(out, in), classifier, Set.of(signature))).isEmpty();
		assertThat(JoinSuggestions.signature(in, out)).isEqualTo(signature);
	}

	@Test
	void eachTransactionIsInOneSuggestionTheClosestOne() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction near = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));
		Transaction far = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(3));

		assertThat(JoinSuggestions.find(List.of(far, out, near), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(List.of(s.first(), s.second())).contains(near));
	}

	@Test
	void manualOrJoinedTransactionsAreNotSuggested() {
		Transaction manual = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.hobbies,
				ClassificationSource.MANUAL);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);

		assertThat(JoinSuggestions.find(List.of(manual, in), classifier, Set.of())).isEmpty();
	}

	@Test
	void theDayLimitsAreInclusive() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(5))),
				classifier, Set.of())).hasSize(1);
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(6))),
				classifier, Set.of())).isEmpty();
		// a entrada pode vir antes da saída, dentro do limite
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.minusDays(5))),
				classifier, Set.of())).hasSize(1);
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.minusDays(6))),
				classifier, Set.of())).isEmpty();

		Transaction sent = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.poupanca,
				ClassificationSource.AUTO);
		assertThat(JoinSuggestions.find(List.of(sent, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(5))),
				classifier, Set.of())).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.ARRIVED));
		assertThat(JoinSuggestions.find(List.of(sent, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(6))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void aRefundOnTheSameDayOrExactlyThirtyDaysLaterCountsButNotAfter() {
		Transaction out = pix(plano.corrente, "-22.57", "Loja", DIA);

		assertThat(JoinSuggestions.find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA)), classifier,
				Set.of())).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REVERSAL));
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.plusDays(30))),
				classifier, Set.of())).hasSize(1);
		assertThat(JoinSuggestions.find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.plusDays(31))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void aTiedPairKeepsTheOnesFoundFirstAndTheSignatureUsesTheFactIds() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);

		JoinSuggestion found = JoinSuggestions.find(List.of(out, in), classifier, Set.of()).getFirst();

		assertThat(found.signature()).isEqualTo(
				"JOIN:" + out.facts().getFirst().id() + ":" + in.facts().getFirst().id());
		assertThat(found.first()).isEqualTo(out);
	}

	@Test
	void aCounterInAnotherAccountIsNotTheArrivedSideSoItFallsBackToATransfer() {
		// a contrapartida está em outra conta que não a do fato que chegou
		Transaction sentToHobbies = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.hobbies,
				ClassificationSource.AUTO);
		Transaction arrived = pix(plano.poupanca, "500.00", "Joaquim", DIA);

		assertThat(JoinSuggestions.find(List.of(sentToHobbies, arrived), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.TRANSFER));
	}
}
