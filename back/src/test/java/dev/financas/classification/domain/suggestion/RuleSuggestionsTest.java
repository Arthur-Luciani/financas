package dev.financas.classification.domain.suggestion;

import static dev.financas.classification.domain.CadastroComRegras.padrao;
import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.pendente;
import static dev.financas.classification.domain.Fatos.pessoa;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.CadastroComRegras;
import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.classification.domain.suggestion.RuleSuggestions.Kind;
import dev.financas.classification.domain.suggestion.RuleSuggestions.Proposal;
import dev.financas.classification.domain.suggestion.RuleSuggestions.Suggestion;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class RuleSuggestionsTest {

	private final Plano plano = new Plano();

	/** Os favorecidos e, para cada um que tem conta, a regra dele (ADR-0036). */
	private Classifier classifier(List<Payee> payees, Rule... padroes) {
		return CadastroComRegras.classifier(plano, payees, List.of(padroes));
	}

	private Classifier classifier() {
		return classifier(List.of());
	}

	private Classifier classifier(List<Rule> rules) {
		return Classifier.of(new Payees(List.of()), rules, plano.contas());
	}

	private Transaction manual(String valor, String nome, Account conta) {
		return pix(plano.corrente, valor, nome).classify(conta, ClassificationSource.MANUAL);
	}

	private Transaction pixDePessoa(String valor, String nome) {
		return pendente(fato(plano.corrente, valor, DIA, Channel.PIX, "PIX ENVIADO", pessoa(nome)));
	}

	@Test
	void aRepeatedManualChoiceForAStoreBecomesItsDefaultAccount() {
		Transaction one = manual("-40.00", "Primor Supermerca", plano.restaurantes);
		Transaction two = manual("-60.00", "PRIMOR SUPERMERCA", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor Supermerca");

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(one, two, pending), classifier(),
				Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.REPEATED);
			assertThat(s.proposal()).isEqualTo(new Proposal(true, null, null, null, null, null, plano.restaurantes.id()));
			assertThat(s.sameCount()).isEqualTo(2);
			assertThat(s.adopt()).isEmpty();
			assertThat(s.signature()).isEqualTo("REPEATED:PRIMOR SUPERMERCA:" + plano.restaurantes.id());
		});
	}

	@Test
	void forAPersonOnlyTheSameValueCountsAndItBecomesAnAmountRule() {
		Transaction one = pixDePessoa("-55.00", "Beltrano Augusto").withTitle("Futebol")
			.classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction two = pixDePessoa("-55.00", "Beltrano Augusto").classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction churrasco = pixDePessoa("-120.00", "Beltrano Augusto")
			.classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction pending = pixDePessoa("-55.00", "Beltrano Augusto");

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(one, two, churrasco, pending),
				classifier(), Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.proposal()).isEqualTo(new Proposal(true, null, null, new BigDecimal("55.00"),
					new BigDecimal("55.00"), "Futebol", plano.esporte.id()));
			assertThat(s.adopt()).containsExactly(one.id(), two.id());
			assertThat(s.sameCount()).isEqualTo(2);
		});
	}

	@Test
	void oneManualChoiceIsNotEnough() {
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, pending), classifier(), Set.of())).isEmpty();
	}

	@Test
	void whenThePayeeAlreadyGivesThatAccountThereIsNothingToSuggest() {
		Payee primor = new Payee(1L, Set.of(PayeeIdentifier.name("PRIMOR")), null);
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction two = manual("-60.00", "Primor", plano.restaurantes);
		Transaction three = manual("-70.00", "Primor", plano.restaurantes);

		assertThat(RuleSuggestions.forTransaction(three, List.of(one, two, three), classifier(List.of(primor), padrao(1L, plano.restaurantes.id())), Set.of()))
			.isEmpty();
	}

	@Test
	void aSimilarNameStartingLikeAPayeeWithADefault() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraVilanova");
		Transaction manualSame = manual("-20.00", "AuroraLagoa", plano.restaurantes);

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(pending, manualSame),
				classifier(List.of(aurora), padrao(1L, plano.restaurantes.id())), Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.SIMILAR);
			assertThat(s.proposal()).isEqualTo(new Proposal(false, Op.STARTS_WITH, "AURORA", null, null, "Aurora",
					plano.restaurantes.id()));
			assertThat(s.adopt()).containsExactly(manualSame.id());
			assertThat(s.signature()).isEqualTo("SIMILAR:AURORAVILANOVA:AURORA:" + plano.restaurantes.id());
			assertThat(s.payeeId()).isEqualTo(1L);
		});
	}

	@Test
	void aSimilarSuggestionLooksOnlyAtTheRulesOfThePayeeThatReachTheDirectionOfTheTransaction() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction outflow = pix(plano.corrente, "-35.00", "AuroraVilanova");
		Rule onlyIn = Rule.of(Rule.Conditions.builder().payee(1L).direction(Direction.IN).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false));
		Rule onlyOut = Rule.of(Rule.Conditions.builder().payee(1L).direction(Direction.OUT).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false));

		assertThat(RuleSuggestions.forTransaction(outflow, List.of(outflow),
				classifier(List.of(aurora), onlyIn), Set.of())).isEmpty();
		assertThat(RuleSuggestions.forTransaction(outflow, List.of(outflow),
				classifier(List.of(aurora), onlyOut), Set.of())).singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.SIMILAR));
	}

	@Test
	void aShortCommonStartOrAPersonNameIsNotSimilar() {
		Payee nor = new Payee(1L, Set.of(PayeeIdentifier.name("NORTE")), null);
		Payee beltrano = new Payee(2L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null);

		assertThat(RuleSuggestions.forTransaction(pix(plano.corrente, "-1.00", "Nordeste"), List.of(),
				classifier(List.of(nor, beltrano), padrao(1L, plano.restaurantes.id()), padrao(2L, plano.pessoas.id())),
				Set.of())).isEmpty();
		Transaction otherBeltrano = pixDePessoa("-1.00", "Beltrano Augusto Souza");
		assertThat(RuleSuggestions.forTransaction(otherBeltrano, List.of(otherBeltrano), classifier(List.of(nor, beltrano), padrao(1L, plano.restaurantes.id()), padrao(2L, plano.pessoas.id())),
				Set.of())).isEmpty();
	}

	@Test
	void aDismissedSuggestionDisappears() {
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction two = manual("-60.00", "Primor", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, two, pending), classifier(),
				Set.of("REPEATED:PRIMOR:" + plano.restaurantes.id()))).isEmpty();
	}

	@Test
	void selfAndAppClassifiedDoNotSuggest() {
		Payee eu = new Payee(1L, Set.of(PayeeIdentifier.name("JOAQUIM")), null);
		Transaction self1 = manual("-10.00", "Joaquim", plano.poupanca);
		Transaction self2 = manual("-20.00", "Joaquim", plano.poupanca);
		Transaction self3 = pix(plano.corrente, "-30.00", "Joaquim");
		assertThat(RuleSuggestions.forTransaction(self3, List.of(self1, self2, self3), classifier(List.of(eu), padrao(1L, plano.proprias.id())), Set.of()))
			.isEmpty();

		Transaction byRule = pix(plano.corrente, "-30.00", "Primor").classify(plano.restaurantes,
				ClassificationSource.RULE);
		assertThat(RuleSuggestions.forTransaction(byRule, List.of(byRule), classifier(), Set.of())).isEmpty();
	}

	@Test
	void aPaymentIntermediarySuggestsLikeAnyPayee() {
		Transaction m1 = manual("-10.00", "Pix Marketplace", plano.hobbies);
		Transaction m2 = manual("-20.00", "Pix Marketplace", plano.hobbies);
		Transaction m3 = pix(plano.corrente, "-30.00", "Pix Marketplace");

		assertThat(RuleSuggestions.forTransaction(m3, List.of(m1, m2, m3), classifier(), Set.of())).isNotEmpty();
	}

	@Test
	void aKnownPayeeWithAnotherDefaultStillGetsTheRepeatedSuggestionAndOnlyItsOwnTransactionsCount() {
		Payee primor = new Payee(1L, Set.of(PayeeIdentifier.name("PRIMOR")), null);
		Payee outro = new Payee(2L, Set.of(PayeeIdentifier.name("OUTRO LUGAR")), null);
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction two = manual("-60.00", "Primor", plano.restaurantes);
		// de outro favorecido, na mesma conta: não conta
		Transaction other = manual("-70.00", "Outro Lugar", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(one, two, other, pending),
				classifier(List.of(primor, outro), padrao(1L, plano.hobbies.id())), Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.REPEATED);
			assertThat(s.sameCount()).isEqualTo(2);
			assertThat(s.payeeId()).isEqualTo(1L);
			assertThat(s.name()).isEqualTo("Primor");
		});
	}

	@Test
	void withoutAPayeeOnlyTheSameNormalizedNameCounts() {
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction other = manual("-60.00", "Primorosa", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, other, pending), classifier(), Set.of()))
			.isEmpty();
	}

	@Test
	void theMostFrequentAccountIsTheOneSuggestedWhenThePendingHasNoneYet() {
		Transaction r1 = manual("-40.00", "Primor", plano.restaurantes);
		Transaction r2 = manual("-60.00", "Primor", plano.restaurantes);
		Transaction h1 = manual("-10.00", "Primor", plano.hobbies);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(r1, r2, h1, pending), classifier(), Set.of()))
			.singleElement()
			.satisfies(s -> assertThat(s.proposal().accountId()).isEqualTo(plano.restaurantes.id()));
	}

	@Test
	void aManualChoiceThatDisagreesWithTheSimilarPayeeIsNotSuggested() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction elsewhere = manual("-35.00", "AuroraVilanova", plano.hobbies);

		assertThat(RuleSuggestions.forTransaction(elsewhere, List.of(elsewhere), classifier(List.of(aurora), padrao(1L, plano.restaurantes.id())), Set.of()))
			.isEmpty();
	}

	@Test
	void theSimilarPayeeWithTheLongestCommonStartWins() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Payee auroraVila = new Payee(2L, Set.of(PayeeIdentifier.name("AURORAVILA")), "Vila");
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraVilanova");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(pending), classifier(List.of(aurora, auroraVila), padrao(1L, plano.restaurantes.id()),
				padrao(2L, plano.hobbies.id())), Set.of()))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.payeeId()).isEqualTo(2L);
				assertThat(s.proposal().counterpartyText()).isEqualTo("AURORAVILA");
			});
	}

	@Test
	void aSimilarPayeeWithARuleToAnOwnAccountWithoutAccountOrAlreadyThisNameDoesNotMatch() {
		Payee self = new Payee(2L, Set.of(PayeeIdentifier.name("AURORALAGOA")), null);
		Payee noDefault = new Payee(3L, Set.of(PayeeIdentifier.name("AURORAMAR")), null);
		Payee same = new Payee(4L, Set.of(PayeeIdentifier.name("AURORAVILANOVA")), null);
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraVilanova");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(pending),
				classifier(List.of(self, noDefault, same), padrao(2L, plano.poupanca.id()), padrao(4L, plano.hobbies.id())),
				Set.of())).isEmpty();
	}

	@Test
	void onlyThePayeeAloneIsTheDefaultOfThePayee() {
		BigDecimal value = new BigDecimal("55.00");
		assertThat(new Proposal(true, null, null, null, null, null, 1L).isPayeeDefault()).isTrue();
		assertThat(new Proposal(false, null, null, null, null, null, 1L).isPayeeDefault()).isFalse();
		assertThat(new Proposal(true, null, null, value, value, null, 1L).isPayeeDefault()).isFalse();
		assertThat(new Proposal(true, null, null, value, null, null, 1L).isPayeeDefault()).isFalse();
		assertThat(new Proposal(true, null, null, null, value, null, 1L).isPayeeDefault()).isFalse();
	}

	@Test
	void theCorrectionOfThePendingItselfCountsAndOtherAccountsDoNot() {
		Transaction own = manual("-40.00", "Primor", plano.restaurantes);
		Transaction sameAccount = manual("-60.00", "Primor", plano.restaurantes);
		Transaction h1 = manual("-10.00", "Primor", plano.hobbies);
		Transaction h2 = manual("-20.00", "Primor", plano.hobbies);

		assertThat(RuleSuggestions.forTransaction(own, List.of(own, sameAccount, h1, h2), classifier(), Set.of()))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.sameCount()).isEqualTo(2);
				assertThat(s.proposal().accountId()).isEqualTo(plano.restaurantes.id());
			});
	}

	@Test
	void aRuleThatAlreadyGivesThatAccountLeavesNothingToSuggest() {
		Rule rule = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false)).withId(2L);
		Rule otherAccount = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions(null, plano.hobbies.id(), false)).withId(3L);
		Rule onlyName = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions("Mercado", null, false)).withId(1L);
		Transaction one = manual("-40.00", "Primor", plano.restaurantes);
		Transaction two = manual("-60.00", "Primor", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");
		List<Transaction> all = List.of(one, two, pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(rule)), Set.of())).isEmpty();
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName, otherAccount)), Set.of()))
			.hasSize(1);
		// a que só dá nome vem antes na ordem, mas é a que dá a conta que decide
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName, rule)), Set.of()))
			.isEmpty();
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName)), Set.of())).hasSize(1);
	}

	@Test
	void theAdoptedOnesOfAPersonAreTheOthersWithTheSameValueButNotThePendingItself() {
		Transaction own = pixDePessoa("-55.00", "Beltrano Augusto").classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction other = pixDePessoa("-55.00", "Beltrano Augusto").classify(plano.esporte,
				ClassificationSource.MANUAL);

		assertThat(RuleSuggestions.forTransaction(own, List.of(own, other), classifier(), Set.of()))
			.singleElement()
			.satisfies(s -> assertThat(s.adopt()).containsExactly(other.id()));
	}

	@Test
	void aSimilarNameWithExactlyTheMinimumLengthAndOnlyTheManualOnesOfThatAccountAreAdopted() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraX");
		Transaction adopted = manual("-20.00", "AuroraLagoa", plano.restaurantes);
		Transaction otherAccount = manual("-20.00", "AuroraMar", plano.hobbies);
		Transaction notMatching = manual("-20.00", "Zeta", plano.restaurantes);
		Transaction byRule = pix(plano.corrente, "-20.00", "AuroraRio").classify(plano.restaurantes,
				ClassificationSource.RULE);

		assertThat(RuleSuggestions.forTransaction(pending,
				List.of(pending, adopted, otherAccount, notMatching, byRule),
				classifier(List.of(aurora), padrao(1L, plano.restaurantes.id())), Set.of()))
			.singleElement()
			.satisfies(s -> assertThat(s.adopt()).containsExactly(adopted.id()));

		Payee aurelio = new Payee(2L, Set.of(PayeeIdentifier.name("AURELIO")), "Aurelio");
		assertThat(RuleSuggestions.forTransaction(pix(plano.corrente, "-35.00", "Aurel"), List.of(),
				classifier(List.of(aurelio), padrao(2L, plano.restaurantes.id())), Set.of())).hasSize(1);
	}

	@Test
	void aSimilarSuggestionIsDismissedBySignatureAndAPayeeOfAPersonOrADocumentDoesNotMatch() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraVilanova");
		assertThat(RuleSuggestions.forTransaction(pending, List.of(pending),
				classifier(List.of(aurora), padrao(1L, plano.restaurantes.id())),
				Set.of("SIMILAR:AURORAVILANOVA:AURORA:" + plano.restaurantes.id()))).isEmpty();

		Payee person = new Payee(2L, Set.of(PayeeIdentifier.name("AURORA VILANOVA")), null);
		Transaction past = pixDePessoa("-20.00", "AURORA VILANOVA").classify(plano.hobbies,
				ClassificationSource.MANUAL);
		assertThat(RuleSuggestions.forTransaction(pending, List.of(pending, past), classifier(List.of(person), padrao(2L, plano.hobbies.id())), Set.of()))
			.isEmpty();

		Payee byDocument = new Payee(3L, Set.of(PayeeIdentifier.document("12345678000199")), null);
		Transaction numbered = pix(plano.corrente, "-35.00", "12345678000 LOJA");
		assertThat(RuleSuggestions.forTransaction(numbered, List.of(numbered), classifier(List.of(byDocument), padrao(3L, plano.hobbies.id())), Set.of()))
			.isEmpty();
	}

	private static final java.time.LocalDate HOJE = DIA.plusDays(30);

	private Transaction manualHa(String valor, Account conta, int dias, String titulo) {
		return pix(plano.corrente, valor, "Loja do Ze", HOJE.minusDays(dias)).classify(conta,
				ClassificationSource.MANUAL).withTitle(titulo);
	}

	private List<Transaction> historico() {
		return List.of(manualHa("-10.00", plano.restaurantes, 1, "Lanche"), manualHa("-20.00", plano.restaurantes, 2, "Lanche"),
				manualHa("-100.00", plano.transporte, 3, "Corrida"));
	}

	@Test
	void aRepeatedChoiceComesBeforeNeedsRuleAndDismissingItBringsNeedsRule() {
		Transaction pending = pix(plano.corrente, "-15.00", "Loja do Ze", HOJE);
		List<Transaction> all = new java.util.ArrayList<>(historico());
		all.add(pending);

		List<Suggestion> first = RuleSuggestions.forTransaction(pending, all, classifier(), Set.of(), HOJE);
		assertThat(first).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REPEATED));

		List<Suggestion> second = RuleSuggestions.forTransaction(pending, all, classifier(),
				Set.of(first.getFirst().signature()), HOJE);
		assertThat(second).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.NEEDS_RULE));
	}

	@Test
	void needsRuleProposesTheRangeOfTheOnlyGroupTheValueFallsIn() {
		Transaction pending = pix(plano.corrente, "-15.00", "Loja do Ze", HOJE);
		List<Transaction> all = new java.util.ArrayList<>(historico());
		all.add(pending);
		Set<String> dismissed = Set.of("REPEATED:LOJA DO ZE:" + plano.restaurantes.id());

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), dismissed, HOJE)).singleElement()
			.satisfies(s -> {
				assertThat(s.kind()).isEqualTo(Kind.NEEDS_RULE);
				assertThat(s.proposal()).isEqualTo(new Proposal(true, null, null, new BigDecimal("10.00"),
						new BigDecimal("20.00"), "Lanche", plano.restaurantes.id()));
				assertThat(s.signature()).isEqualTo("NEEDS_RULE:key:LOJA DO ZE:MIXED_CATEGORIES");
				assertThat(s.hint().count()).isEqualTo(3);
			});
	}

	@Test
	void needsRuleProposesTheValueOfThisOneWhenItFallsInNoGroupOrInTwo() {
		Set<String> dismissed = Set.of("REPEATED:LOJA DO ZE:" + plano.restaurantes.id());
		Transaction outside = pix(plano.corrente, "-50.00", "Loja do Ze", HOJE);
		List<Transaction> all = new java.util.ArrayList<>(historico());
		all.add(outside);
		Proposal equal = new Proposal(true, null, null, new BigDecimal("50.00"), new BigDecimal("50.00"), null, null);

		assertThat(RuleSuggestions.forTransaction(outside, all, classifier(), dismissed, HOJE)).singleElement()
			.satisfies(s -> assertThat(s.proposal()).isEqualTo(equal));

		// 15 cai nas faixas de restaurantes (10 a 20) e de transporte (5 a 30)
		List<Transaction> overlapping = new java.util.ArrayList<>(historico());
		overlapping.add(manualHa("-5.00", plano.transporte, 4, "Corrida"));
		overlapping.add(manualHa("-30.00", plano.transporte, 5, "Corrida"));
		Transaction inBoth = pix(plano.corrente, "-15.00", "Loja do Ze", HOJE);
		overlapping.add(inBoth);
		Set<String> both = Set.of(dismissed.iterator().next(), "REPEATED:LOJA DO ZE:" + plano.transporte.id());
		assertThat(RuleSuggestions.forTransaction(inBoth, overlapping, classifier(), both, HOJE))
			.singleElement()
			.satisfies(s -> assertThat(s.proposal().accountId()).isNull());
	}

	@Test
	void withoutTodayThereIsNoNeedsRule() {
		Transaction pending = pix(plano.corrente, "-50.00", "Loja do Ze", HOJE);
		List<Transaction> all = new java.util.ArrayList<>(historico());
		all.add(pending);
		Set<String> dismissed = Set.of("REPEATED:LOJA DO ZE:" + plano.restaurantes.id());

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), dismissed)).isEmpty();
	}
}
