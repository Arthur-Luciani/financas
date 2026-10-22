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
}
