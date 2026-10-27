package dev.financas.classification.domain.rule;

import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.nome;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;

class PayeeRulesTest {

	private static final LocalDate DIA = LocalDate.of(2026, 3, 10);

	private final Plano plano = new Plano();

	private static Rule saved(long id, int priority, Rule rule) {
		return rule.withId(id).withPriority(priority);
	}

	private Entry saida() {
		return fato(plano.corrente, "-40.00", DIA, Channel.PIX, "PIX ENVIADO", nome("BELTRANO AUGUSTO"));
	}

	private Entry entrada() {
		return fato(plano.corrente, "40.00", DIA, Channel.PIX, "PIX RECEBIDO", nome("BELTRANO AUGUSTO"));
	}

	@Test
	void theRuleWithoutDirectionIsOneConditionAndOneAccount() {
		long esporte = plano.esporte.id();

		Rule rule = PayeeRules.rule(3L, null, esporte);

		assertThat(rule.when()).isEqualTo(Rule.Conditions.builder().payee(3L).build());
		assertThat(rule.then()).isEqualTo(new Rule.Actions(null, esporte, false));
		assertThat(rule.when().specificity()).isEqualTo(1);
	}

	@Test
	void theRuleWithDirectionHasTwoConditions() {
		long poupanca = plano.poupanca.id();

		assertThat(PayeeRules.rule(3L, Direction.OUT, poupanca).when())
			.isEqualTo(Rule.Conditions.builder().payee(3L).direction(Direction.OUT).build());
		assertThat(PayeeRules.rule(3L, Direction.IN, poupanca).when())
			.isEqualTo(Rule.Conditions.builder().payee(3L).direction(Direction.IN).build());
	}

	@Test
	void aRuleIsRecognizedAsThePayeesByItsShape() {
		long esporte = plano.esporte.id();

		assertThat(PayeeRules.isOf(PayeeRules.rule(3L, null, esporte), 3L)).isTrue();
		assertThat(PayeeRules.isOf(PayeeRules.rule(3L, Direction.IN, esporte), 3L)).isTrue();
		assertThat(PayeeRules.isOf(PayeeRules.rule(3L, Direction.OUT, esporte), 3L)).isTrue();
		assertThat(PayeeRules.isOf(PayeeRules.rule(4L, null, esporte), 3L)).isFalse();
	}

	@Test
	void aRuleWithMoreThanThePayeeAndTheDirectionIsNotThePayeesRule() {
		long esporte = plano.esporte.id();
		Rule withName = Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("Futebol", esporte, false));
		Rule extraordinary = Rule.of(Rule.Conditions.builder().payee(3L).build(),
				new Rule.Actions(null, esporte, true));
		Rule withValue = Rule.of(Rule.Conditions.builder().payee(3L).amount(BigDecimal.TEN, null).build(),
				new Rule.Actions(null, esporte, false));
		Rule withDirectionAndValue = Rule.of(
				Rule.Conditions.builder().payee(3L).direction(Direction.OUT).amount(BigDecimal.TEN, null).build(),
				new Rule.Actions(null, esporte, false));
		Rule noAccount = Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("Futebol", null, false));

		for (Rule rule : List.of(withName, extraordinary, withValue, withDirectionAndValue, noAccount)) {
			assertThat(PayeeRules.isOf(rule, 3L)).isFalse();
		}
	}

	@Test
	void theRulesOfAPayeeAreTheOnesWithItsShapeInEffectiveOrder() {
		Rule any = saved(1, 1, PayeeRules.rule(3L, null, plano.esporte.id()));
		Rule out = saved(2, 2, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));
		Rule other = saved(3, 3, PayeeRules.rule(4L, null, plano.esporte.id()));
		Rule named = saved(4, 4,
				Rule.of(Rule.Conditions.builder().payee(3L).build(), new Rule.Actions("X", null, false)));

		assertThat(PayeeRules.of(List.of(any, out, other, named), 3L)).containsExactly(out, any);
		assertThat(PayeeRules.of(List.of(any, out, other, named), 9L)).isEmpty();
	}

	@Test
	void theDirectionRuleDecidesOnlyItsDirection() {
		Rule out = saved(1, 1, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));

		assertThat(PayeeRules.deciding(List.of(out), 3L, saida())).contains(out);
		assertThat(PayeeRules.deciding(List.of(out), 3L, entrada())).isEmpty();
	}

	@Test
	void theDirectionRuleDecidesBeforeTheOneWithoutDirectionEvenIfItIsLower() {
		Rule any = saved(1, 1, PayeeRules.rule(3L, null, plano.esporte.id()));
		Rule out = saved(2, 9, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));

		assertThat(PayeeRules.deciding(List.of(any, out), 3L, saida())).contains(out);
		assertThat(PayeeRules.deciding(List.of(any, out), 3L, entrada())).contains(any);
	}

	@Test
	void theFirstInEffectiveOrderDecidesAmongTheSameShape() {
		Rule first = saved(1, 1, PayeeRules.rule(3L, null, plano.esporte.id()));
		Rule second = saved(2, 2, PayeeRules.rule(3L, null, plano.hobbies.id()));

		assertThat(PayeeRules.deciding(List.of(second, first), 3L, saida())).contains(first);
	}

	@Test
	void theRuleOfAnotherPayeeOrAnotherShapeNeverDecides() {
		Rule others = saved(1, 1, PayeeRules.rule(4L, null, plano.esporte.id()));
		Rule named = saved(2, 2, Rule.of(Rule.Conditions.builder().payee(3L).build(),
				new Rule.Actions("X", plano.esporte.id(), false)));

		assertThat(PayeeRules.deciding(List.of(others, named), 3L, saida())).isEmpty();
	}

	@Test
	void theShownAccountIsTheOneOfTheRuleWithoutDirection() {
		Rule any = saved(1, 1, PayeeRules.rule(3L, null, plano.esporte.id()));
		Rule out = saved(2, 2, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));

		assertThat(PayeeRules.shownAccount(List.of(any), 3L)).contains(plano.esporte.id());
		assertThat(PayeeRules.shownAccount(List.of(any, out), 3L)).contains(plano.esporte.id());
	}

	@Test
	void theShownAccountIsTheCommonOneOfTheTwoDirectionsWhenTheyAgree() {
		Rule out = saved(1, 1, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));
		Rule in = saved(2, 2, PayeeRules.rule(3L, Direction.IN, plano.poupanca.id()));

		assertThat(PayeeRules.shownAccount(List.of(out, in), 3L)).contains(plano.poupanca.id());
	}

	@Test
	void thereIsNoShownAccountWhenTheDirectionsDisagreeOrOnlyOneExists() {
		Rule out = saved(1, 1, PayeeRules.rule(3L, Direction.OUT, plano.poupanca.id()));
		Rule in = saved(2, 2, PayeeRules.rule(3L, Direction.IN, plano.corrente.id()));

		assertThat(PayeeRules.shownAccount(List.of(out, in), 3L)).isEmpty();
		assertThat(PayeeRules.shownAccount(List.of(out), 3L)).isEqualTo(Optional.empty());
		assertThat(PayeeRules.shownAccount(List.of(), 3L)).isEmpty();
	}

	@Test
	void thereIsNoShownAccountFromTheRuleOfAnotherPayee() {
		Rule others = saved(1, 1, PayeeRules.rule(4L, null, plano.esporte.id()));

		assertThat(PayeeRules.shownAccount(List.of(others), 3L)).isEmpty();
	}
}
