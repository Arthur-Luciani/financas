package dev.financas.classification.domain.suggestion;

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

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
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

	private Classifier classifier(Payee... payees) {
		return Classifier.of(new Payees(List.of(payees)), List.of(), plano.contas());
	}

	private Transaction manual(String valor, String nome, Account conta) {
		return pix(plano.corrente, valor, nome).classify(conta, ClassificationSource.MANUAL);
	}

	private Transaction pixDePessoa(String valor, String nome) {
		return pendente(fato(plano.corrente, valor, DIA, Channel.PIX, "PIX ENVIADO", pessoa(nome)));
	}

	@Test
	void aRepeatedManualChoiceForAStoreBecomesItsDefaultAccount() {
		Transaction one = manual("-40.00", "Giassi Supermerca", plano.restaurantes);
		Transaction two = manual("-60.00", "GIASSI SUPERMERCA", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Giassi Supermerca");

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(one, two, pending), classifier(),
				Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.REPEATED);
			assertThat(s.proposal()).isEqualTo(new Proposal(true, null, null, null, null, null, plano.restaurantes.id()));
			assertThat(s.sameCount()).isEqualTo(2);
			assertThat(s.adopt()).isEmpty();
			assertThat(s.signature()).isEqualTo("REPEATED:GIASSI SUPERMERCA:" + plano.restaurantes.id());
		});
	}

	@Test
	void forAPersonOnlyTheSameValueCountsAndItBecomesAnAmountRule() {
		Transaction one = pixDePessoa("-55.00", "Matheus Henrique").withTitle("Futebol")
			.classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction two = pixDePessoa("-55.00", "Matheus Henrique").classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction churrasco = pixDePessoa("-120.00", "Matheus Henrique")
			.classify(plano.esporte, ClassificationSource.MANUAL);
		Transaction pending = pixDePessoa("-55.00", "Matheus Henrique");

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
		Transaction one = manual("-40.00", "Giassi", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Giassi");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, pending), classifier(), Set.of())).isEmpty();
	}

	@Test
	void whenThePayeeAlreadyGivesThatAccountThereIsNothingToSuggest() {
		Payee giassi = new Payee(1L, Set.of(PayeeIdentifier.name("GIASSI")), null, plano.restaurantes.id(), false);
		Transaction one = manual("-40.00", "Giassi", plano.restaurantes);
		Transaction two = manual("-60.00", "Giassi", plano.restaurantes);
		Transaction three = manual("-70.00", "Giassi", plano.restaurantes);

		assertThat(RuleSuggestions.forTransaction(three, List.of(one, two, three), classifier(giassi), Set.of()))
			.isEmpty();
	}

	@Test
	void aSimilarNameStartingLikeAPayeeWithADefault() {
		Payee norden = new Payee(1L, Set.of(PayeeIdentifier.name("NORDEN")), "Norden", plano.restaurantes.id(), false);
		Transaction pending = pix(plano.corrente, "-35.00", "NordenBlumenau");
		Transaction manualSame = manual("-20.00", "NordenJoinville", plano.restaurantes);

		List<Suggestion> suggestions = RuleSuggestions.forTransaction(pending, List.of(pending, manualSame),
				classifier(norden), Set.of());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.kind()).isEqualTo(Kind.SIMILAR);
			assertThat(s.proposal()).isEqualTo(new Proposal(false, Op.STARTS_WITH, "NORDEN", null, null, "Norden",
					plano.restaurantes.id()));
			assertThat(s.adopt()).containsExactly(manualSame.id());
			assertThat(s.signature()).isEqualTo("SIMILAR:NORDENBLUMENAU:NORDEN:" + plano.restaurantes.id());
			assertThat(s.payeeId()).isEqualTo(1L);
		});
	}

	@Test
	void aShortCommonStartOrAPersonNameIsNotSimilar() {
		Payee nor = new Payee(1L, Set.of(PayeeIdentifier.name("NORTE")), null, plano.restaurantes.id(), false);
		Payee matheus = new Payee(2L, Set.of(PayeeIdentifier.name("MATHEUS HENRIQUE")), null, plano.pessoas.id(),
				false);

		assertThat(RuleSuggestions.forTransaction(pix(plano.corrente, "-1.00", "Nordeste"), List.of(),
				classifier(nor, matheus), Set.of())).isEmpty();
		Transaction otherMatheus = pixDePessoa("-1.00", "Matheus Henrique Souza");
		assertThat(RuleSuggestions.forTransaction(otherMatheus, List.of(otherMatheus), classifier(nor, matheus),
				Set.of())).isEmpty();
	}

	@Test
	void aDismissedSuggestionDisappears() {
		Transaction one = manual("-40.00", "Giassi", plano.restaurantes);
		Transaction two = manual("-60.00", "Giassi", plano.restaurantes);
		Transaction pending = pix(plano.corrente, "-30.00", "Giassi");

		assertThat(RuleSuggestions.forTransaction(pending, List.of(one, two, pending), classifier(),
				Set.of("REPEATED:GIASSI:" + plano.restaurantes.id()))).isEmpty();
	}

	@Test
	void genericSelfAndAppClassifiedDoNotSuggest() {
		Payee eu = new Payee(1L, Set.of(PayeeIdentifier.name("ARTHUR")), null, null, true);
		Transaction self1 = manual("-10.00", "Arthur", plano.poupanca);
		Transaction self2 = manual("-20.00", "Arthur", plano.poupanca);
		Transaction self3 = pix(plano.corrente, "-30.00", "Arthur");
		assertThat(RuleSuggestions.forTransaction(self3, List.of(self1, self2, self3), classifier(eu), Set.of()))
			.isEmpty();

		Transaction m1 = manual("-10.00", "Pix Marketplace", plano.hobbies);
		Transaction m2 = manual("-20.00", "Pix Marketplace", plano.hobbies);
		Transaction m3 = pix(plano.corrente, "-30.00", "Pix Marketplace");
		assertThat(RuleSuggestions.forTransaction(m3, List.of(m1, m2, m3), classifier(), Set.of())).isEmpty();

		Transaction byRule = pix(plano.corrente, "-30.00", "Giassi").classify(plano.restaurantes,
				ClassificationSource.RULE);
		assertThat(RuleSuggestions.forTransaction(byRule, List.of(byRule), classifier(), Set.of())).isEmpty();
	}
}
