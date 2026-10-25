package dev.financas.classification.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class RuleOrderTest {

	private static Rule rule(long id, int priority) {
		return new Rule(id, priority, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
				new Rule.Actions("R" + id, null, false));
	}

	private final List<Rule> rules = List.of(rule(1, 1), rule(2, 2), rule(3, 3));

	@Test
	void aRuleWithoutIdOnTopLeavesTheOthersInPlace() {
		Rule unsaved = new Rule(null, 0, true, Rule.Conditions.builder().direction(Direction.IN).build(),
				new Rule.Actions("Nova", null, false));

		List<Rule> ordered = RuleOrder.onTop(rules, unsaved);

		assertThat(ordered).extracting(Rule::id).containsExactly(null, 1L, 2L, 3L);
		assertThat(RuleOrder.changed(rules, ordered)).hasSize(4);
	}

	@Test
	void anExistingRuleOnTopReplacesItself() {
		assertThat(RuleOrder.onTop(rules, rule(3, 9))).extracting(Rule::id).containsExactly(3L, 1L, 2L);
	}

	@Test
	void changedIgnoresTheRulesWhosePriorityStayed() {
		assertThat(RuleOrder.changed(rules, rules)).isEmpty();
	}

	@Test
	void sortsByPriorityThenId() {
		assertThat(RuleOrder.sorted(List.of(rule(3, 2), rule(2, 1), rule(1, 2)))).extracting(Rule::id)
			.containsExactly(2L, 1L, 3L);
	}

	@Test
	void aNewRuleGoesOnTopAndTheOthersAreRenumbered() {
		Rule created = rule(4, 0);

		List<Rule> ordered = RuleOrder.onTop(rules, created);

		assertThat(ordered).extracting(Rule::id).containsExactly(4L, 1L, 2L, 3L);
		assertThat(ordered).extracting(Rule::priority).containsExactly(1, 2, 3, 4);
	}

	@Test
	void placesARuleRightAboveAnother() {
		List<Rule> ordered = RuleOrder.above(rules, rules.get(2), 2L);

		assertThat(ordered).extracting(Rule::id).containsExactly(1L, 3L, 2L);
		assertThat(ordered).extracting(Rule::priority).containsExactly(1, 2, 3);
	}

	@Test
	void aboveAnUnknownRuleIsRefused() {
		assertThatThrownBy(() -> RuleOrder.above(rules, rules.get(0), 9L))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A regra 9 não existe");
	}

	@Test
	void reorderNeedsEveryRuleOnce() {
		assertThat(RuleOrder.reorder(rules, List.of(3L, 1L, 2L))).extracting(Rule::id).containsExactly(3L, 1L, 2L);
		assertThatThrownBy(() -> RuleOrder.reorder(rules, List.of(3L, 1L)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A nova ordem precisa ter todas as regras, uma vez cada");
		assertThatThrownBy(() -> RuleOrder.reorder(rules, List.of(3L, 1L, 1L)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void changedAreOnlyTheRulesWhosePriorityMoved() {
		List<Rule> ordered = RuleOrder.above(rules, rules.get(2), 2L);

		assertThat(RuleOrder.changed(rules, ordered)).extracting(Rule::id).containsExactly(3L, 2L);
	}

	private static Rule withConditions(long id, int priority, int conditions) {
		Rule.Conditions.Builder builder = Rule.Conditions.builder().payee(1L);
		if (conditions > 1) {
			builder.direction(Direction.OUT);
		}
		if (conditions > 2) {
			builder.account(7L);
		}
		return new Rule(id, priority, true, builder.build(), new Rule.Actions("R" + id, null, false));
	}

	@Test
	void theRuleWithMoreConditionsGoesFirstEvenWithAWorsePriority() {
		List<Rule> mixed = List.of(withConditions(1, 1, 1), withConditions(2, 2, 3), withConditions(3, 3, 2));

		assertThat(RuleOrder.sorted(mixed)).extracting(Rule::id).containsExactly(2L, 3L, 1L);
	}

	@Test
	void theSameSpecificityIsTiedByPriorityThenId() {
		List<Rule> tied = List.of(withConditions(3, 2, 2), withConditions(2, 1, 2), withConditions(1, 2, 2));

		assertThat(RuleOrder.sorted(tied)).extracting(Rule::id).containsExactly(2L, 1L, 3L);
	}

	@Test
	void precedesFollowsTheSameOrderAsSorted() {
		Rule specific = withConditions(2, 9, 2);
		Rule loose = withConditions(1, 1, 1);

		assertThat(RuleOrder.precedes(specific, loose)).isTrue();
		assertThat(RuleOrder.precedes(loose, specific)).isFalse();
		assertThat(RuleOrder.precedes(withConditions(1, 1, 2), withConditions(2, 1, 2))).isTrue();
		assertThat(RuleOrder.precedes(loose, loose)).isFalse();
	}

	@Test
	void aNewRuleOnTopOnlyWinsWithinItsSpecificity() {
		List<Rule> existing = List.of(withConditions(1, 1, 2), withConditions(2, 2, 1));
		Rule created = new Rule(null, 0, true, Rule.Conditions.builder().payee(5L).build(),
				new Rule.Actions("Nova", null, false));

		List<Rule> ordered = RuleOrder.onTop(existing, created);

		// a manual: a nova no topo; a efetiva: a de duas condições segue na frente da nova, de uma
		assertThat(ordered).extracting(Rule::id).containsExactly(null, 1L, 2L);
		assertThat(RuleOrder.sorted(withIds(ordered))).extracting(Rule::id).containsExactly(1L, 9L, 2L);
	}

	private static List<Rule> withIds(List<Rule> rules) {
		return rules.stream().map(rule -> rule.id() == null ? rule.withId(9L) : rule).toList();
	}

	@Test
	void manualMovesKeepTheManualOrderAcrossSpecificities() {
		List<Rule> mixed = List.of(withConditions(1, 1, 1), withConditions(2, 2, 3), withConditions(3, 3, 2));

		List<Rule> ordered = RuleOrder.above(mixed, mixed.get(2), 1L);

		// a lista manual (prioridade) é 3, 1, 2; a efetiva continua pela especificidade
		assertThat(ordered).extracting(Rule::id).containsExactly(3L, 1L, 2L);
		assertThat(ordered).extracting(Rule::priority).containsExactly(1, 2, 3);
		assertThat(RuleOrder.sorted(ordered)).extracting(Rule::id).containsExactly(2L, 3L, 1L);
	}
}
