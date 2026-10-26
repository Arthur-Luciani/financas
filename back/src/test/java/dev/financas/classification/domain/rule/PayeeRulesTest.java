package dev.financas.classification.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.PayeeRules.Kind;

class PayeeRulesTest {

	private final Plano plano = new Plano();

	private final long proprias = plano.proprias.id();

	private final Payee semNada = new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null, null, false);

	private Payee comPadrao(long account) {
		return new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null, account, false);
	}

	private Payee souEu(Long account) {
		return new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null, account, true);
	}

	private static Rule saved(long id, int priority, Rule rule) {
		return rule.withId(id).withPriority(priority);
	}

	@Test
	void aPayeeWithoutDefaultNorSelfWantsNoRule() {
		assertThat(PayeeRules.wanted(semNada, proprias)).isEmpty();
	}

	@Test
	void theDefaultIsOneRuleWithJustThePayee() {
		long esporte = plano.esporte.id();

		assertThat(PayeeRules.wanted(comPadrao(esporte), proprias)).isEqualTo(Map.of(Kind.DEFAULT, esporte));

		Rule rule = PayeeRules.rule(3L, Kind.DEFAULT, esporte);
		assertThat(rule.when()).isEqualTo(Rule.Conditions.builder().payee(3L).build());
		assertThat(rule.then()).isEqualTo(new Rule.Actions(null, esporte, false));
		assertThat(rule.when().specificity()).isEqualTo(1);
	}

	@Test
	void selfIsTwoRulesOneForEachDirection() {
		long poupanca = plano.poupanca.id();

		assertThat(PayeeRules.wanted(souEu(poupanca), proprias))
			.isEqualTo(Map.of(Kind.SELF_OUT, poupanca, Kind.SELF_IN, poupanca));
		assertThat(PayeeRules.rule(3L, Kind.SELF_OUT, poupanca).when())
			.isEqualTo(Rule.Conditions.builder().payee(3L).direction(Direction.OUT).build());
		assertThat(PayeeRules.rule(3L, Kind.SELF_IN, poupanca).when())
			.isEqualTo(Rule.Conditions.builder().payee(3L).direction(Direction.IN).build());
	}

	@Test
	void selfWithoutAnAccountGoesToOwnUntrackedAccounts() {
		assertThat(PayeeRules.wanted(souEu(null), proprias))
			.isEqualTo(Map.of(Kind.SELF_OUT, proprias, Kind.SELF_IN, proprias));
	}

	@Test
	void selfReplacesTheDefault() {
		assertThat(PayeeRules.wanted(souEu(plano.poupanca.id()), proprias)).doesNotContainKey(Kind.DEFAULT);
	}

	@Test
	void theKindIsRecognizedByTheShapeOfTheRule() {
		long esporte = plano.esporte.id();

		assertThat(PayeeRules.kindOf(PayeeRules.rule(3L, Kind.DEFAULT, esporte), 3L)).contains(Kind.DEFAULT);
		assertThat(PayeeRules.kindOf(PayeeRules.rule(3L, Kind.SELF_IN, esporte), 3L)).contains(Kind.SELF_IN);
		assertThat(PayeeRules.kindOf(PayeeRules.rule(3L, Kind.SELF_OUT, esporte), 3L)).contains(Kind.SELF_OUT);
		assertThat(PayeeRules.kindOf(PayeeRules.rule(4L, Kind.DEFAULT, esporte), 3L)).isEmpty();
	}

	@Test
	void aRuleWithMoreThanThePayeeIsNotThePayeesRule() {
		long esporte = plano.esporte.id();
		Rule withName = Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("Futebol", esporte, false));
		Rule extraordinary = Rule.of(Rule.Conditions.builder().payee(3L).build(),
				new Rule.Actions(null, esporte, true));
		Rule withValue = Rule.of(Rule.Conditions.builder().payee(3L).amount(java.math.BigDecimal.TEN, null).build(),
				new Rule.Actions(null, esporte, false));
		Rule noAccount = Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("Futebol", null, false));

		for (Rule rule : List.of(withName, extraordinary, withValue, noAccount)) {
			assertThat(PayeeRules.kindOf(rule, 3L)).isEmpty();
		}
	}

	@Test
	void givingTheFirstDefaultCreatesTheRuleBelowTheOthers() {
		Rule other = saved(1, 7, Rule.of(Rule.Conditions.builder().direction(Direction.OUT).build(),
				new Rule.Actions("Saída", null, false)));

		PayeeRules.Plan plan = PayeeRules.sync(semNada, comPadrao(plano.esporte.id()), List.of(other), proprias);

		assertThat(plan.delete()).isEmpty();
		assertThat(plan.save()).hasSize(1);
		Rule created = plan.save().getFirst();
		assertThat(created.id()).isNull();
		assertThat(created.priority()).isEqualTo(8);
		assertThat(created.decidesTheSameAs(PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()))).isTrue();
	}

	@Test
	void aNewPayeeIsCreatedFromNothing() {
		PayeeRules.Plan plan = PayeeRules.sync(null, comPadrao(plano.esporte.id()), List.of(), proprias);

		assertThat(plan.save()).hasSize(1);
		assertThat(plan.save().getFirst().priority()).isEqualTo(1);
	}

	@Test
	void changingTheDefaultEditsTheRuleInPlace() {
		Rule existing = saved(5, 2, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));

		PayeeRules.Plan plan = PayeeRules.sync(comPadrao(plano.esporte.id()), comPadrao(plano.hobbies.id()),
				List.of(existing), proprias);

		assertThat(plan.delete()).isEmpty();
		assertThat(plan.save()).containsExactly(existing.withActions(new Rule.Actions(null, plano.hobbies.id(), false)));
		assertThat(plan.save().getFirst().id()).isEqualTo(5L);
		assertThat(plan.save().getFirst().priority()).isEqualTo(2);
	}

	@Test
	void takingTheDefaultOffDeletesTheRule() {
		Rule existing = saved(5, 2, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));

		PayeeRules.Plan plan = PayeeRules.sync(comPadrao(plano.esporte.id()), semNada, List.of(existing), proprias);

		assertThat(plan.save()).isEmpty();
		assertThat(plan.delete()).containsExactly(5L);
	}

	@Test
	void whatTheKindDidNotChangeIsLeftAlone() {
		Rule existing = saved(5, 2, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));
		Payee renamed = comPadrao(plano.esporte.id()).withNickname("Beltrano");

		PayeeRules.Plan plan = PayeeRules.sync(comPadrao(plano.esporte.id()), renamed, List.of(existing), proprias);

		assertThat(plan.save()).isEmpty();
		assertThat(plan.delete()).isEmpty();
	}

	@Test
	void aRuleTheUserMadeIsNotTouchedWhenThePayeeNeverHadADefault() {
		Rule byHand = saved(5, 2, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));

		PayeeRules.Plan plan = PayeeRules.sync(semNada, semNada.withNickname("Beltrano"), List.of(byHand), proprias);

		assertThat(plan.save()).isEmpty();
		assertThat(plan.delete()).isEmpty();
	}

	@Test
	void becomingSelfSwapsTheDefaultForTheTwoSelfRules() {
		Rule existing = saved(5, 2, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));

		PayeeRules.Plan plan = PayeeRules.sync(comPadrao(plano.esporte.id()), souEu(null), List.of(existing), proprias);

		assertThat(plan.delete()).containsExactly(5L);
		assertThat(plan.save()).extracting(rule -> PayeeRules.kindOf(rule, 3L).orElseThrow())
			.containsExactlyInAnyOrder(Kind.SELF_OUT, Kind.SELF_IN);
		assertThat(plan.save()).extracting(rule -> rule.then().counterAccountId()).containsOnly(proprias);
		assertThat(plan.save()).extracting(Rule::priority).containsExactly(3, 4);
	}

	@Test
	void changingTheAccountOfSelfEditsBothRules() {
		Rule out = saved(5, 2, PayeeRules.rule(3L, Kind.SELF_OUT, proprias));
		Rule in = saved(6, 3, PayeeRules.rule(3L, Kind.SELF_IN, proprias));

		PayeeRules.Plan plan = PayeeRules.sync(souEu(null), souEu(plano.poupanca.id()), List.of(out, in), proprias);

		assertThat(plan.delete()).isEmpty();
		assertThat(plan.save()).extracting(Rule::id).containsExactlyInAnyOrder(5L, 6L);
		assertThat(plan.save()).extracting(rule -> rule.then().counterAccountId()).containsOnly(plano.poupanca.id());
	}

	@Test
	void ceasingToBeSelfDeletesTheTwoRules() {
		Rule out = saved(5, 2, PayeeRules.rule(3L, Kind.SELF_OUT, proprias));
		Rule in = saved(6, 3, PayeeRules.rule(3L, Kind.SELF_IN, proprias));

		PayeeRules.Plan plan = PayeeRules.sync(souEu(null), semNada, List.of(out, in), proprias);

		assertThat(plan.save()).isEmpty();
		assertThat(plan.delete()).containsExactlyInAnyOrder(5L, 6L);
	}

	@Test
	void theRuleOfAnotherPayeeIsNeverTouched() {
		Rule others = saved(5, 2, PayeeRules.rule(4L, Kind.DEFAULT, plano.esporte.id()));

		PayeeRules.Plan plan = PayeeRules.sync(comPadrao(plano.esporte.id()), semNada, List.of(others), proprias);

		assertThat(plan.save()).isEmpty();
		assertThat(plan.delete()).isEmpty();
	}

	@Test
	void theRulesOfAPayeeAreTheOnesWithItsShape() {
		Rule a = saved(1, 1, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));
		Rule b = saved(2, 2, PayeeRules.rule(4L, Kind.DEFAULT, plano.esporte.id()));
		Rule c = saved(3, 3, Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("X", null, false)));

		assertThat(PayeeRules.of(List.of(a, b, c), 3L)).containsExactly(a);
		assertThat(PayeeRules.of(List.of(a, b, c), 9L)).isEmpty();
		assertThat(Optional.of(PayeeRules.of(List.of(a), 3L).getFirst().id())).contains(1L);
	}

	@Test
	void selfAndTheDefaultAreReadFromTheRules() {
		Rule asDefault = saved(1, 1, PayeeRules.rule(3L, Kind.DEFAULT, plano.esporte.id()));
		Rule asSelf = saved(2, 2, PayeeRules.rule(4L, Kind.SELF_IN, proprias));

		assertThat(PayeeRules.defaultAccount(List.of(asDefault, asSelf), 3L)).contains(plano.esporte.id());
		assertThat(PayeeRules.defaultAccount(List.of(asDefault, asSelf), 4L)).isEmpty();
		assertThat(PayeeRules.isSelf(List.of(asDefault, asSelf), 4L)).isTrue();
		assertThat(PayeeRules.isSelf(List.of(asDefault, asSelf), 3L)).isFalse();
	}
}
