package dev.financas.classification.domain.suggestion;

import static dev.financas.classification.domain.CadastroComRegras.padrao;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.CadastroComRegras;
import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.suggestion.RuleHints.Hint;
import dev.financas.classification.domain.suggestion.RuleHints.Signal;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class RuleHintsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 28);

	private static final String NAME = "key:LOJA DO ZE";

	private final Plano plano = new Plano();

	private Classifier classifier(List<Payee> payees, Rule... rules) {
		return CadastroComRegras.classifier(plano, payees, List.of(rules));
	}

	private Transaction manual(String valor, Account conta, int daysAgo) {
		return pix(plano.corrente, valor, "Loja do Ze", TODAY.minusDays(daysAgo)).classify(conta,
				ClassificationSource.MANUAL);
	}

	private java.util.Optional<Hint> hint(Classifier classifier, Set<String> dismissed, Transaction... all) {
		return RuleHints.forIdentity(NAME, List.of(all), classifier, TODAY, dismissed);
	}

	private java.util.Optional<Hint> hint(Transaction... all) {
		return hint(classifier(List.of()), Set.of(), all);
	}

	@Test
	void threeManualInTwoCategoriesIsMixedCategories() {
		assertThat(hint(manual("-10.00", plano.restaurantes, 1), manual("-20.00", plano.restaurantes, 2),
				manual("-30.00", plano.transporte, 3)))
			.hasValueSatisfying(h -> {
				assertThat(h.signal()).isEqualTo(Signal.MIXED_CATEGORIES);
				assertThat(h.count()).isEqualTo(3);
				assertThat(h.categories()).isEqualTo(2);
				assertThat(h.signature()).isEqualTo("NEEDS_RULE:" + NAME + ":MIXED_CATEGORIES");
			});
	}

	@Test
	void twoManualDoNotFire() {
		assertThat(hint(manual("-10.00", plano.restaurantes, 1), manual("-30.00", plano.transporte, 3))).isEmpty();
	}

	@Test
	void theThirdOutsideTheWindowDoesNotFireAndTheEdgeDayCounts() {
		Transaction one = manual("-10.00", plano.restaurantes, 1);
		Transaction two = manual("-20.00", plano.transporte, 2);
		assertThat(hint(one, two, manual("-30.00", plano.transporte, RuleHints.WINDOW_DAYS + 1))).isEmpty();
		assertThat(hint(one, two, manual("-30.00", plano.transporte, RuleHints.WINDOW_DAYS))).isPresent();
	}

	@Test
	void threeManualInTheSameCategoryDoNotMixCategories() {
		assertThat(hint(manual("-10.00", plano.restaurantes, 1), manual("-20.00", plano.restaurantes, 2),
				manual("-30.00", plano.restaurantes, 3)))
			.isEmpty();
	}

	@Test
	void theSameValueThreeTimesAmongOtherValuesIsRepeatedAmount() {
		assertThat(hint(manual("-55.00", plano.restaurantes, 1), manual("-55.00", plano.restaurantes, 2),
				manual("-55.00", plano.restaurantes, 3), manual("-12.00", plano.restaurantes, 4)))
			.hasValueSatisfying(h -> {
				assertThat(h.signal()).isEqualTo(Signal.REPEATED_AMOUNT);
				assertThat(h.count()).isEqualTo(3);
				assertThat(h.amount()).isEqualByComparingTo(new BigDecimal("55"));
			});
	}

	@Test
	void theSameValueThreeTimesWithoutAnotherValueDoesNotFire() {
		assertThat(hint(manual("-55.00", plano.restaurantes, 1), manual("-55.00", plano.restaurantes, 2),
				manual("-55.00", plano.restaurantes, 3)))
			.isEmpty();
	}

	@Test
	void theOtherValueMayBeAnAppClassifiedOne() {
		Transaction byRule = pix(plano.corrente, "-12.00", "Loja do Ze", TODAY.minusDays(4))
			.classify(plano.restaurantes, ClassificationSource.RULE);
		assertThat(hint(manual("-55.00", plano.restaurantes, 1), manual("-55.00", plano.restaurantes, 2),
				manual("-55.00", plano.restaurantes, 3), byRule))
			.hasValueSatisfying(h -> assertThat(h.signal()).isEqualTo(Signal.REPEATED_AMOUNT));
	}

	@Test
	void manyOverridesOfThePayeeCategoryRuleIsOverridden() {
		Payee ze = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA DO ZE")), null);
		Classifier classifier = classifier(List.of(ze), padrao(1L, plano.restaurantes.id()));

		assertThat(RuleHints.forIdentity("payee:1", List.of(manual("-10.00", plano.transporte, 1),
				manual("-20.00", plano.transporte, 2), manual("-30.00", plano.transporte, 3)), classifier, TODAY,
				Set.of()))
			.hasValueSatisfying(h -> {
				assertThat(h.signal()).isEqualTo(Signal.OVERRIDDEN);
				assertThat(h.count()).isEqualTo(3);
			});
		// sem a regra de categoria, as 3 na mesma conta não são trocas
		assertThat(RuleHints.forIdentity("payee:1", List.of(manual("-10.00", plano.transporte, 1),
				manual("-20.00", plano.transporte, 2), manual("-30.00", plano.transporte, 3)),
				classifier(List.of(ze)), TODAY, Set.of()))
			.isEmpty();
	}

	@Test
	void overridesToTwoCategoriesAreMixedCategoriesFirst() {
		Payee ze = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA DO ZE")), null);
		Classifier classifier = classifier(List.of(ze), padrao(1L, plano.restaurantes.id()));

		assertThat(RuleHints.forIdentity("payee:1", List.of(manual("-10.00", plano.transporte, 1),
				manual("-20.00", plano.esporte, 2), manual("-30.00", plano.transporte, 3)), classifier, TODAY,
				Set.of()))
			.hasValueSatisfying(h -> assertThat(h.signal()).isEqualTo(Signal.MIXED_CATEGORIES));
	}

	@Test
	void theDismissedReasonDisappears() {
		Transaction[] all = { manual("-10.00", plano.restaurantes, 1), manual("-20.00", plano.restaurantes, 2),
				manual("-30.00", plano.transporte, 3) };

		assertThat(hint(classifier(List.of()), Set.of("NEEDS_RULE:" + NAME + ":MIXED_CATEGORIES"), all)).isEmpty();
	}

	@Test
	void dismissingTheFirstReasonLetsTheNextOneCount() {
		Transaction[] all = { manual("-55.00", plano.restaurantes, 1), manual("-55.00", plano.restaurantes, 2),
				manual("-55.00", plano.restaurantes, 3), manual("-12.00", plano.transporte, 4) };

		assertThat(hint(all)).hasValueSatisfying(h -> assertThat(h.signal()).isEqualTo(Signal.MIXED_CATEGORIES));
		assertThat(hint(classifier(List.of()), Set.of("NEEDS_RULE:" + NAME + ":MIXED_CATEGORIES"), all))
			.hasValueSatisfying(h -> assertThat(h.signal()).isEqualTo(Signal.REPEATED_AMOUNT));
	}

	@Test
	void whenTheRulesAlreadyGiveTheChosenAccountItDoesNotAppear() {
		Payee ze = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA DO ZE")), null);
		Rule small = Rule.of(Rule.Conditions.builder().payee(1L).amount(new BigDecimal("0"), new BigDecimal("15"))
			.build(), new Rule.Actions(null, plano.restaurantes.id(), false)).withId(1L).withPriority(1);
		Rule big = Rule.of(Rule.Conditions.builder().payee(1L).amount(new BigDecimal("15.01"), new BigDecimal("100"))
			.build(), new Rule.Actions(null, plano.transporte.id(), false)).withId(2L).withPriority(2);
		Classifier classifier = classifier(List.of(ze), small, big);

		assertThat(RuleHints.forIdentity("payee:1", List.of(manual("-10.00", plano.restaurantes, 1),
				manual("-12.00", plano.restaurantes, 2), manual("-30.00", plano.transporte, 3)), classifier, TODAY,
				Set.of()))
			.isEmpty();
	}

	@Test
	void theSelfPayeeNeverAppears() {
		Payee me = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA DO ZE")), null);
		Classifier classifier = classifier(List.of(me), padrao(1L, plano.poupanca.id()));

		assertThat(RuleHints.forIdentity("payee:1", List.of(manual("-10.00", plano.restaurantes, 1),
				manual("-20.00", plano.restaurantes, 2), manual("-30.00", plano.transporte, 3)), classifier, TODAY,
				Set.of()))
			.isEmpty();
	}

	@Test
	void allGroupsByIdentity() {
		Transaction other = pix(plano.corrente, "-5.00", "Outra Loja", TODAY.minusDays(1)).classify(plano.esporte,
				ClassificationSource.MANUAL);
		Map<String, Hint> found = RuleHints.all(List.of(manual("-10.00", plano.restaurantes, 1),
				manual("-20.00", plano.restaurantes, 2), manual("-30.00", plano.transporte, 3), other),
				classifier(List.of()), TODAY, Set.of());

		assertThat(found).containsOnlyKeys(NAME);
	}

	@Test
	void repeatedAmountNeedsThreeInsideTheWindow() {
		Transaction other = manual("-12.00", plano.restaurantes, 4);
		Transaction a = manual("-55.00", plano.restaurantes, 1);
		Transaction b = manual("-55.00", plano.restaurantes, 2);

		assertThat(hint(a, b, other)).isEmpty();
		assertThat(hint(a, b, manual("-55.00", plano.restaurantes, RuleHints.WINDOW_DAYS + 1), other)).isEmpty();
		assertThat(hint(a, b, manual("-55.00", plano.restaurantes, RuleHints.WINDOW_DAYS), other)).isPresent();
	}

	@Test
	void overriddenNeedsThreeInsideTheWindow() {
		Payee ze = new Payee(1L, Set.of(PayeeIdentifier.name("LOJA DO ZE")), null);
		Classifier classifier = classifier(List.of(ze), padrao(1L, plano.restaurantes.id()));
		Transaction a = manual("-10.00", plano.transporte, 1);
		Transaction b = manual("-20.00", plano.transporte, 2);

		assertThat(RuleHints.forIdentity("payee:1", List.of(a, b), classifier, TODAY, Set.of())).isEmpty();
		assertThat(RuleHints.forIdentity("payee:1",
				List.of(a, b, manual("-30.00", plano.transporte, RuleHints.WINDOW_DAYS + 1)), classifier, TODAY,
				Set.of()))
			.isEmpty();
		assertThat(RuleHints.forIdentity("payee:1",
				List.of(a, b, manual("-30.00", plano.transporte, RuleHints.WINDOW_DAYS)), classifier, TODAY, Set.of()))
			.isPresent();
	}
}
