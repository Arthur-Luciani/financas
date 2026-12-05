package dev.financas.classification.domain.suggestion;

import static dev.financas.classification.domain.CadastroComRegras.padrao;
import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.pendente;
import static dev.financas.classification.domain.Fatos.pessoa;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.CadastroComRegras;
import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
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

	private Transaction manualDePessoa(String valor, String nome, Account conta) {
		return pixDePessoa(valor, nome).classify(conta, ClassificationSource.MANUAL);
	}

	private List<Transaction> tres(String nome, Account conta) {
		return List.of(manual("-40.00", nome, conta), manual("-60.00", nome, conta), manual("-70.00", nome, conta));
	}

	private static List<Transaction> com(List<Transaction> base, Transaction... mais) {
		List<Transaction> all = new ArrayList<>(base);
		all.addAll(List.of(mais));
		return all;
	}

	@Test
	void threeManualChoicesForAStoreInTheSameAccountBecomeItsDefault() {
		Transaction pending = pix(plano.corrente, "-30.00", "Primor Supermerca");
		List<Transaction> all = com(List.of(manual("-40.00", "Primor Supermerca", plano.restaurantes),
				manual("-60.00", "PRIMOR SUPERMERCA", plano.restaurantes),
				manual("-70.00", "Primor Supermerca", plano.restaurantes)), pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), Set.of())).singleElement()
			.satisfies(s -> {
				assertThat(s.kind()).isEqualTo(Kind.REPEATED);
				assertThat(s.proposal()).isEqualTo(new Proposal(null, null, null, plano.restaurantes.id()));
				assertThat(s.sameCount()).isEqualTo(3);
				assertThat(s.adopt()).isEmpty();
				assertThat(s.signature()).isEqualTo("REPEATED:PRIMOR SUPERMERCA:" + plano.restaurantes.id());
			});
	}

	@Test
	void manualChoicesOfAnyTimeSustainTheRepeatedSuggestion() {
		// três de março sustentam a sugestão em novembro: a "repetida" não tem janela
		LocalDate novembro = LocalDate.of(2026, 11, 14);
		LocalDate marco = LocalDate.of(2026, 3, 10);
		List<Transaction> deMarco = List.of(
				pix(plano.corrente, "-40.00", "Primor Supermerca", marco).classify(plano.restaurantes,
						ClassificationSource.MANUAL),
				pix(plano.corrente, "-60.00", "Primor Supermerca", marco.plusDays(1)).classify(plano.restaurantes,
						ClassificationSource.MANUAL),
				pix(plano.corrente, "-70.00", "Primor Supermerca", marco.plusDays(2)).classify(plano.restaurantes,
						ClassificationSource.MANUAL));
		Transaction pending = pix(plano.corrente, "-30.00", "Primor Supermerca", novembro);

		// as escolhas à mão da contraparte entram à parte da janela, que não as alcança
		List<Suggestion> found = RuleSuggestions.forTransaction(pending, deMarco, List.of(pending), classifier(),
				Set.of(), novembro);

		assertThat(found).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.REPEATED);
			assertThat(s.sameCount()).isEqualTo(3);
		});
		assertThat(RuleSuggestions.forTransaction(pending, com(deMarco, pending), classifier(), Set.of(), novembro))
			.isEqualTo(found);
	}

	@Test
	void needsRuleOnlyLooksAtTheWindowGivenApart() {
		Transaction pending = pendenteHoje("-15.00");
		List<Transaction> all = com(historico(), pending);

		// a "pede regra" lê só a janela; as escolhas à mão da contraparte não a sustentam sozinhas
		assertThat(RuleSuggestions.forTransaction(pending, List.of(), all, classifier(), Set.of(), HOJE))
			.isEqualTo(RuleSuggestions.forTransaction(pending, all, classifier(), Set.of(), HOJE))
			.singleElement()
			.satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.NEEDS_RULE));
		assertThat(RuleSuggestions.forTransaction(pending, all, List.of(pending), classifier(), Set.of(), HOJE))
			.isEmpty();
	}

	@Test
	void twoManualChoicesAreNotEnough() {
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");
		List<Transaction> all = List.of(manual("-40.00", "Primor", plano.restaurantes),
				manual("-60.00", "Primor", plano.restaurantes), pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), Set.of())).isEmpty();
	}

	@Test
	void oneManualChoiceInAnotherAccountIsEnoughToSuggestNothing() {
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");
		List<Transaction> all = com(tres("Primor", plano.restaurantes), manual("-10.00", "Primor", plano.hobbies),
				pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), Set.of())).isEmpty();
	}

	@Test
	void theCorrectedTransactionItselfIsNotPartOfTheBaseButItsChoiceMustAgree() {
		Transaction own = manual("-40.00", "Primor", plano.restaurantes);
		List<Transaction> twoOthers = List.of(own, manual("-60.00", "Primor", plano.restaurantes),
				manual("-70.00", "Primor", plano.restaurantes));
		assertThat(RuleSuggestions.forTransaction(own, twoOthers, classifier(), Set.of())).isEmpty();

		assertThat(RuleSuggestions.forTransaction(own, com(tres("Primor", plano.restaurantes), own), classifier(),
				Set.of()))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.sameCount()).isEqualTo(3);
				assertThat(s.proposal().accountId()).isEqualTo(plano.restaurantes.id());
			});

		Transaction elsewhere = manual("-40.00", "Primor", plano.hobbies);
		assertThat(RuleSuggestions.forTransaction(elsewhere, com(tres("Primor", plano.restaurantes), elsewhere),
				classifier(), Set.of())).isEmpty();
	}

	@Test
	void forAPersonOnlyTheSameValueCountsAndItBecomesAnAmountRule() {
		Transaction one = manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte).withTitle("Futebol");
		Transaction two = manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte);
		Transaction three = manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte).withTitle("Futebol");
		// outro valor, outra categoria: o churrasco não atrapalha o futebol
		Transaction churrasco = manualDePessoa("-120.00", "Beltrano Augusto", plano.restaurantes);
		Transaction pending = pixDePessoa("-55.00", "Beltrano Augusto");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, two, three, churrasco, pending), classifier(),
				Set.of()))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.proposal()).isEqualTo(new Proposal(new BigDecimal("55.00"), new BigDecimal("55.00"),
						"Futebol", plano.esporte.id()));
				assertThat(s.adopt()).containsExactly(one.id(), two.id(), three.id());
				assertThat(s.sameCount()).isEqualTo(3);
			});
	}

	@Test
	void aSuggestionShapedAsARuleIsNotMadeForATransactionThatFollowsARule() {
		Payee beltrano = new Payee(1L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null);
		Transaction own = manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte);
		List<Transaction> all = List.of(own, manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte),
				manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte),
				manualDePessoa("-55.00", "Beltrano Augusto", plano.esporte));

		assertThat(RuleSuggestions.forTransaction(own, all, classifier(List.of(beltrano)), Set.of())).hasSize(1);
		// aceitar editaria a regra que ela segue (a do favorecido, para Pessoas), em vez de criar outra
		assertThat(RuleSuggestions.forTransaction(own, all,
				classifier(List.of(beltrano), padrao(1L, plano.pessoas.id())), Set.of())).isEmpty();
	}

	@Test
	void whenThePayeeAlreadyGivesThatAccountThereIsNothingToSuggest() {
		Payee primor = new Payee(1L, Set.of(PayeeIdentifier.name("PRIMOR")), null);
		Transaction own = manual("-80.00", "Primor", plano.restaurantes);

		assertThat(RuleSuggestions.forTransaction(own, com(tres("Primor", plano.restaurantes), own),
				classifier(List.of(primor), padrao(1L, plano.restaurantes.id())), Set.of()))
			.isEmpty();
	}

	@Test
	void aRuleThatAlreadyGivesThatAccountLeavesNothingToSuggest() {
		Rule rule = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false)).withId(2L);
		Rule otherAccount = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions(null, plano.hobbies.id(), false)).withId(3L);
		Rule onlyName = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Primor")).build(),
				new Rule.Actions("Mercado", null, false)).withId(1L);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");
		List<Transaction> all = com(tres("Primor", plano.restaurantes), pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(rule)), Set.of())).isEmpty();
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName, otherAccount)), Set.of()))
			.hasSize(1);
		// a que só dá nome vem antes na ordem, mas é a que dá a conta que decide
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName, rule)), Set.of()))
			.isEmpty();
		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(List.of(onlyName)), Set.of())).hasSize(1);
	}

	@Test
	void aDismissedSuggestionDisappears() {
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, com(tres("Primor", plano.restaurantes), pending),
				classifier(), Set.of("REPEATED:PRIMOR:" + plano.restaurantes.id()))).isEmpty();
	}

	@Test
	void selfAndAppClassifiedDoNotSuggest() {
		Payee eu = new Payee(1L, Set.of(PayeeIdentifier.name("JOAQUIM")), null);
		Transaction pending = pix(plano.corrente, "-30.00", "Joaquim");
		assertThat(RuleSuggestions.forTransaction(pending, com(tres("Joaquim", plano.poupanca), pending),
				classifier(List.of(eu), padrao(1L, plano.proprias.id())), Set.of()))
			.isEmpty();

		Transaction byRule = pix(plano.corrente, "-30.00", "Primor").classify(plano.restaurantes,
				ClassificationSource.RULE);
		assertThat(RuleSuggestions.forTransaction(byRule, com(tres("Primor", plano.restaurantes), byRule),
				classifier(), Set.of())).isEmpty();
	}

	@Test
	void aPaymentIntermediarySuggestsLikeAnyPayee() {
		Transaction pending = pix(plano.corrente, "-30.00", "Pix Marketplace");

		assertThat(RuleSuggestions.forTransaction(pending, com(tres("Pix Marketplace", plano.hobbies), pending),
				classifier(), Set.of())).isNotEmpty();
	}

	@Test
	void aKnownPayeeWithAnotherDefaultStillGetsTheRepeatedSuggestionAndOnlyItsOwnTransactionsCount() {
		Payee primor = new Payee(1L, Set.of(PayeeIdentifier.name("PRIMOR")), null);
		Payee outro = new Payee(2L, Set.of(PayeeIdentifier.name("OUTRO LUGAR")), null);
		// de outro favorecido, em outra conta: não discorda
		Transaction other = manual("-70.00", "Outro Lugar", plano.transporte);
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");

		assertThat(RuleSuggestions.forTransaction(pending, com(tres("Primor", plano.restaurantes), other, pending),
				classifier(List.of(primor, outro), padrao(1L, plano.hobbies.id())), Set.of()))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.kind()).isEqualTo(Kind.REPEATED);
				assertThat(s.sameCount()).isEqualTo(3);
				assertThat(s.payeeId()).isEqualTo(1L);
				assertThat(s.name()).isEqualTo("Primor");
			});
	}

	@Test
	void withoutAPayeeOnlyTheSameNormalizedNameCounts() {
		Transaction pending = pix(plano.corrente, "-30.00", "Primor");
		List<Transaction> all = List.of(manual("-40.00", "Primor", plano.restaurantes),
				manual("-50.00", "Primor", plano.restaurantes), manual("-60.00", "Primorosa", plano.restaurantes),
				pending);

		assertThat(RuleSuggestions.forTransaction(pending, all, classifier(), Set.of())).isEmpty();
	}

	@Test
	void aSimilarNameIsNoLongerSuggested() {
		Payee aurora = new Payee(1L, Set.of(PayeeIdentifier.name("AURORA")), "Aurora");
		Transaction pending = pix(plano.corrente, "-35.00", "AuroraVilanova");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(pending),
				classifier(List.of(aurora), padrao(1L, plano.restaurantes.id())), Set.of(), HOJE)).isEmpty();
	}

	@Test
	void onlyWithoutAmountsIsTheDefaultOfThePayee() {
		BigDecimal value = new BigDecimal("55.00");
		assertThat(new Proposal(null, null, null, 1L).isPayeeDefault()).isTrue();
		assertThat(new Proposal(value, value, null, 1L).isPayeeDefault()).isFalse();
		assertThat(new Proposal(value, null, null, 1L).isPayeeDefault()).isFalse();
		assertThat(new Proposal(null, value, null, 1L).isPayeeDefault()).isFalse();
	}

	// ---------- pede regra ----------

	private static final LocalDate HOJE = DIA.plusDays(30);

	private Transaction manualHa(String valor, Account conta, int dias, String titulo) {
		return pix(plano.corrente, valor, "Loja do Ze", HOJE.minusDays(dias)).classify(conta,
				ClassificationSource.MANUAL).withTitle(titulo);
	}

	private Transaction pendenteHoje(String valor) {
		return pix(plano.corrente, valor, "Loja do Ze", HOJE);
	}

	/** Lanches de 10 a 20 em Restaurantes (3) e uma corrida de 100 em Transporte: categorias diferentes. */
	private List<Transaction> historico() {
		return List.of(manualHa("-10.00", plano.restaurantes, 1, "Lanche"),
				manualHa("-12.00", plano.restaurantes, 2, "Lanche"), manualHa("-20.00", plano.restaurantes, 3, "Lanche"),
				manualHa("-100.00", plano.transporte, 4, "Corrida"));
	}

	@Test
	void needsRuleProposesTheRangeOfTheOnlyGroupWithThreeManualChoices() {
		Transaction pending = pendenteHoje("-15.00");

		assertThat(RuleSuggestions.forTransaction(pending, com(historico(), pending), classifier(), Set.of(), HOJE))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.kind()).isEqualTo(Kind.NEEDS_RULE);
				assertThat(s.proposal()).isEqualTo(new Proposal(new BigDecimal("10.00"), new BigDecimal("20.00"),
						"Lanche", plano.restaurantes.id()));
				assertThat(s.signature()).isEqualTo("NEEDS_RULE:key:LOJA DO ZE:MIXED_CATEGORIES");
				assertThat(s.hint().count()).isEqualTo(4);
			});
	}

	@Test
	void withoutThreeManualChoicesInTheGroupNeedsRuleSuggestsNothing() {
		// a corrida de 100: o grupo dela tem uma só
		Transaction ride = pendenteHoje("-100.00");
		assertThat(RuleSuggestions.forTransaction(ride, com(historico(), ride), classifier(), Set.of(), HOJE)).isEmpty();

		// fora de toda faixa
		Transaction outside = pendenteHoje("-50.00");
		assertThat(RuleSuggestions.forTransaction(outside, com(historico(), outside), classifier(), Set.of(), HOJE))
			.isEmpty();

		// só 2 lanches
		List<Transaction> twoSnacks = List.of(manualHa("-10.00", plano.restaurantes, 1, "Lanche"),
				manualHa("-20.00", plano.restaurantes, 2, "Lanche"), manualHa("-100.00", plano.transporte, 3, "Corrida"));
		Transaction pending = pendenteHoje("-15.00");
		assertThat(RuleSuggestions.forTransaction(pending, com(twoSnacks, pending), classifier(), Set.of(), HOJE))
			.isEmpty();
	}

	@Test
	void theTransactionItselfDoesNotSustainItsOwnProposal() {
		// a corrida classificada à mão: sem ela, o grupo de Transporte fica vazio
		Transaction ride = manualHa("-100.00", plano.transporte, 0, "Corrida");
		List<Transaction> all = com(historico().subList(0, 3), ride, manualHa("-90.00", plano.transporte, 5, "Corrida"),
				manualHa("-95.00", plano.transporte, 6, "Corrida"));
		assertThat(RuleSuggestions.forTransaction(ride, all, classifier(), Set.of(), HOJE)).isEmpty();

		all.add(manualHa("-110.00", plano.transporte, 7, "Corrida"));
		assertThat(RuleSuggestions.forTransaction(ride, all, classifier(), Set.of(), HOJE)).singleElement()
			.satisfies(s -> assertThat(s.proposal()).isEqualTo(new Proposal(new BigDecimal("90.00"),
					new BigDecimal("110.00"), "Corrida", plano.transporte.id())));
	}

	@Test
	void aChoiceOfAnotherAccountInsideTheRangeBlocksTheProposal() {
		// 12 em Transporte cai dentro de 10 a 20, embora 15 não caia na faixa (12 a 12) de Transporte
		List<Transaction> all = List.of(manualHa("-10.00", plano.restaurantes, 1, "Lanche"),
				manualHa("-18.00", plano.restaurantes, 2, "Lanche"), manualHa("-20.00", plano.restaurantes, 3, "Lanche"),
				manualHa("-12.00", plano.transporte, 4, "Corrida"));
		Transaction pending = pendenteHoje("-15.00");

		assertThat(RuleSuggestions.forTransaction(pending, com(all, pending), classifier(), Set.of(), HOJE)).isEmpty();
	}

	@Test
	void onlyManualChoicesInsideTheWindowAreTheBase() {
		Transaction appClassified = pix(plano.corrente, "-14.00", "Loja do Ze", HOJE.minusDays(5))
			.classify(plano.restaurantes, ClassificationSource.RULE);
		List<Transaction> all = List.of(manualHa("-10.00", plano.restaurantes, 1, "Lanche"),
				manualHa("-20.00", plano.restaurantes, 2, "Lanche"),
				manualHa("-16.00", plano.restaurantes, RuleHints.WINDOW_DAYS + 1, "Lanche"), appClassified,
				manualHa("-100.00", plano.transporte, 3, "Corrida"), manualHa("-90.00", plano.transporte, 4, "Corrida"));
		Transaction pending = pendenteHoje("-15.00");

		assertThat(RuleSuggestions.forTransaction(pending, com(all, pending), classifier(), Set.of(), HOJE)).isEmpty();
	}

	@Test
	void needsRuleIsNotSuggestedForATransactionThatFollowsARule() {
		Rule naming = Rule.of(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Loja do Ze")).build(),
				new Rule.Actions("Zé", null, false)).withId(1L);
		Transaction pending = pendenteHoje("-15.00");

		assertThat(RuleSuggestions.forTransaction(pending, com(historico(), pending), classifier(List.of(naming)),
				Set.of(), HOJE)).isEmpty();
	}

	@Test
	void aRepeatedChoiceComesBeforeNeedsRuleAndDismissingItBringsNeedsRule() {
		// 3 de 15 em Restaurantes, entre outros valores (a corrida pendente de 40): mesmo valor repetido
		List<Transaction> all = List.of(manualHa("-15.00", plano.restaurantes, 1, "Lanche"),
				manualHa("-15.00", plano.restaurantes, 2, "Lanche"), manualHa("-15.00", plano.restaurantes, 3, "Lanche"),
				pix(plano.corrente, "-40.00", "Loja do Ze", HOJE.minusDays(4)));
		Transaction pending = pendenteHoje("-15.00");
		List<Transaction> withPending = com(all, pending);

		List<Suggestion> first = RuleSuggestions.forTransaction(pending, withPending, classifier(), Set.of(), HOJE);
		assertThat(first).singleElement().satisfies(s -> assertThat(s.kind()).isEqualTo(Kind.REPEATED));

		assertThat(RuleSuggestions.forTransaction(pending, withPending, classifier(),
				Set.of(first.getFirst().signature()), HOJE))
			.singleElement()
			.satisfies(s -> {
				assertThat(s.kind()).isEqualTo(Kind.NEEDS_RULE);
				assertThat(s.hint().signal()).isEqualTo(RuleHints.Signal.REPEATED_AMOUNT);
				assertThat(s.proposal()).isEqualTo(new Proposal(new BigDecimal("15.00"), new BigDecimal("15.00"),
						"Lanche", plano.restaurantes.id()));
			});
	}

	@Test
	void withoutTodayThereIsNoNeedsRule() {
		Transaction pending = pendenteHoje("-15.00");

		assertThat(RuleSuggestions.forTransaction(pending, com(historico(), pending), classifier(), Set.of())).isEmpty();
	}

	@Test
	void theProposalForAPayeeNeedsTheSameBase() {
		Transaction pending = pendenteHoje("-15.00");
		List<Transaction> all = com(historico(), pending);

		assertThat(RuleSuggestions.proposalFor("key:LOJA DO ZE", pending, all, classifier(), HOJE))
			.contains(new Proposal(new BigDecimal("10.00"), new BigDecimal("20.00"), "Lanche", plano.restaurantes.id()));
		Transaction ride = pendenteHoje("-100.00");
		assertThat(RuleSuggestions.proposalFor("key:LOJA DO ZE", ride, com(historico(), ride), classifier(), HOJE))
			.isEmpty();
	}
}
