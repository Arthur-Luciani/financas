package dev.financas.classification.domain.suggestion;

import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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

	/**
	 * As junções de todas as transações, conferidas contra as dos grupos candidatos ({@link JoinSuggestions#candidates}):
	 * cada caso vale igual com a entrada filtrada, que é o que a consulta do banco entrega (#558, etapa 4). As
	 * assinaturas dos pares aceitos ({@link JoinSuggestions#signatures}) são as que os descartes precisam.
	 */
	private static List<JoinSuggestion> find(List<Transaction> all, Classifier classifier, Set<String> dismissed) {
		List<JoinSuggestion> found = JoinSuggestions.find(all, classifier, dismissed);
		assertThat(JoinSuggestions.find(JoinSuggestions.candidates(all), classifier, dismissed))
			.as("com só os grupos candidatos")
			.isEqualTo(found);
		Set<String> accepted = JoinSuggestions.signatures(all, classifier);
		assertThat(JoinSuggestions.find(all, classifier, dismissed.stream().filter(accepted::contains)
			.collect(Collectors.toSet())))
			.as("com só os descartes dos pares aceitos")
			.isEqualTo(found);
		assertThat(found).allSatisfy(s -> assertThat(accepted).contains(s.signature()));
		return found;
	}

	@Test
	void theCandidatesAreTheWholeGroupsOfTheSameValueThatHaveAPossiblePair() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));
		// do mesmo valor, longe do par: entra porque o grupo tem par
		Transaction old = pix(plano.corrente, "-500.00", "Joaquim", DIA.minusDays(200));
		// sem par possível: o mesmo sinal, ou longe demais
		Transaction alone = pix(plano.corrente, "-80.00", "Loja", DIA);
		Transaction sameSign = pix(plano.poupanca, "-80.00", "Loja", DIA);
		Transaction far = pix(plano.corrente, "33.00", "Loja", DIA);
		Transaction farOther = pix(plano.corrente, "-33.00", "Loja", DIA.plusDays(JoinSuggestions.REVERSAL_DAYS + 1));
		// a mais de um fato fica de fora, como na busca
		Transaction joined = pix(plano.corrente, "-500.00", "Joaquim", DIA)
			.join(pix(plano.poupanca, "500.00", "Joaquim", DIA), ClassificationSource.MANUAL);

		assertThat(JoinSuggestions.candidates(List.of(old, alone, out, sameSign, far, in, farOther, joined)))
			.containsExactly(old, out, in);
		// a até 30 dias, a entrada e a saída da mesma conta são um par possível (o estorno)
		Transaction back = pix(plano.corrente, "33.00", "Loja", DIA.plusDays(JoinSuggestions.REVERSAL_DAYS));
		assertThat(JoinSuggestions.candidates(List.of(farOther, back))).containsExactly(farOther, back);
	}

	@Test
	void oppositeValuesInTwoAccountsOfYoursAreATransfer() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));

		List<JoinSuggestion> suggestions = find(List.of(out, in), classifier, Set.of());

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

		assertThat(find(List.of(out, in), classifier, Set.of())).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.TRANSFER);
			assertThat(s.first().join(s.second(), ClassificationSource.MANUAL).counters()).isEmpty();
		});
	}

	@Test
	void farApartOrDifferentValuesAreNot() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);

		assertThat(find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(9))),
				classifier, Set.of())).isEmpty();
		assertThat(find(List.of(out, pix(plano.poupanca, "499.00", "Joaquim", DIA)), classifier,
				Set.of())).isEmpty();
	}

	@Test
	void theOtherSideOfATransferAlreadyClassifiedArrives() {
		// "sou eu" com a poupança: a saída já é transferência para ela
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.poupanca,
				ClassificationSource.AUTO);
		Transaction arrived = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));

		List<JoinSuggestion> suggestions = find(List.of(out, arrived), classifier, Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.ARRIVED);
			assertThat(s.first().join(s.second(), ClassificationSource.MANUAL).counters()).isEmpty();
		});
	}

	@Test
	void aRefundWithoutTheMarkInTheSameAccount() {
		Transaction out = pix(plano.corrente, "-22.57", "Loja", DIA);
		Transaction back = pix(plano.corrente, "22.57", "Loja", DIA.plusDays(12));

		assertThat(find(List.of(out, back), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REVERSAL));
		assertThat(find(List.of(out, pix(plano.corrente, "22.57", "Outra", DIA.plusDays(2))),
				classifier, Set.of())).isEmpty();
		assertThat(find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.minusDays(1))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void notTheSameThingIsRemembered() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);
		String signature = JoinSuggestions.signature(out, in);

		assertThat(find(List.of(out, in), classifier, Set.of(signature))).isEmpty();
		assertThat(JoinSuggestions.signature(in, out)).isEqualTo(signature);
	}

	@Test
	void eachTransactionIsInOneSuggestionTheClosestOne() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction near = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(1));
		Transaction far = pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(3));

		assertThat(find(List.of(far, out, near), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(List.of(s.first(), s.second())).contains(near));
	}

	@Test
	void manualOrJoinedTransactionsAreNotSuggested() {
		Transaction manual = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.hobbies,
				ClassificationSource.MANUAL);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);

		assertThat(find(List.of(manual, in), classifier, Set.of())).isEmpty();
	}

	@Test
	void theDayLimitsAreInclusive() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		assertThat(find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(5))),
				classifier, Set.of())).hasSize(1);
		assertThat(find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(6))),
				classifier, Set.of())).isEmpty();
		// a entrada pode vir antes da saída, dentro do limite
		assertThat(find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.minusDays(5))),
				classifier, Set.of())).hasSize(1);
		assertThat(find(List.of(out, pix(plano.poupanca, "500.00", "Joaquim", DIA.minusDays(6))),
				classifier, Set.of())).isEmpty();

		Transaction sent = pix(plano.corrente, "-500.00", "Joaquim", DIA).classify(plano.poupanca,
				ClassificationSource.AUTO);
		assertThat(find(List.of(sent, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(5))),
				classifier, Set.of())).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.ARRIVED));
		assertThat(find(List.of(sent, pix(plano.poupanca, "500.00", "Joaquim", DIA.plusDays(6))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void aRefundOnTheSameDayOrExactlyThirtyDaysLaterCountsButNotAfter() {
		Transaction out = pix(plano.corrente, "-22.57", "Loja", DIA);

		assertThat(find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA)), classifier,
				Set.of())).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REVERSAL));
		assertThat(find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.plusDays(30))),
				classifier, Set.of())).hasSize(1);
		assertThat(find(List.of(out, pix(plano.corrente, "22.57", "Loja", DIA.plusDays(31))),
				classifier, Set.of())).isEmpty();
	}

	@Test
	void aTiedPairKeepsTheOnesFoundFirstAndTheSignatureUsesTheFactIds() {
		Transaction out = pix(plano.corrente, "-500.00", "Joaquim", DIA);
		Transaction in = pix(plano.poupanca, "500.00", "Joaquim", DIA);

		JoinSuggestion found = find(List.of(out, in), classifier, Set.of()).getFirst();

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

		assertThat(find(List.of(sentToHobbies, arrived), classifier, Set.of())).singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.TRANSFER));
	}
}
