package dev.financas.classification.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * A ordem efetiva das regras (ADR-0036, item 1): mais condições primeiro, a prioridade desempata, o id
 * desempata a prioridade.
 */
class RuleOrderPropertyTest {

	@Provide
	Arbitrary<List<Rule>> rules() {
		Arbitrary<int[]> shape = Arbitraries.integers().between(1, 4).array(int[].class).ofSize(2);
		return shape.list().ofMaxSize(12).map(shapes -> {
			List<Rule> rules = new ArrayList<>();
			for (int i = 0; i < shapes.size(); i++) {
				rules.add(rule(i + 1L, shapes.get(i)[0], shapes.get(i)[1]));
			}
			return rules;
		});
	}

	private static Rule rule(long id, int priority, int conditions) {
		Rule.Conditions.Builder builder = Rule.Conditions.builder().payee(1L);
		if (conditions > 1) {
			builder.direction(Direction.IN);
		}
		if (conditions > 2) {
			builder.account(2L);
		}
		if (conditions > 3) {
			builder.days(1, 9);
		}
		return new Rule(id, priority, true, builder.build(), new Rule.Actions("R" + id, null, false));
	}

	@Property
	void sortedIsAPermutationInTheEffectiveOrder(@ForAll("rules") List<Rule> rules) {
		List<Rule> sorted = RuleOrder.sorted(rules);

		assertThat(sorted).containsExactlyInAnyOrderElementsOf(rules);
		for (int i = 1; i < sorted.size(); i++) {
			assertThat(RuleOrder.precedes(sorted.get(i), sorted.get(i - 1))).isFalse();
			assertThat(sorted.get(i - 1).when().specificity()).isGreaterThanOrEqualTo(sorted.get(i).when().specificity());
		}
	}

	@Property
	void sortingTwiceChangesNothingAndDoesNotDependOnTheInputOrder(@ForAll("rules") List<Rule> rules) {
		List<Rule> sorted = RuleOrder.sorted(rules);

		assertThat(RuleOrder.sorted(sorted)).isEqualTo(sorted);
		assertThat(RuleOrder.sorted(rules.reversed())).isEqualTo(sorted);
	}

	@Property
	void aNewRuleOnTopPrecedesEveryExistingRuleOfItsSpecificity(@ForAll("rules") List<Rule> rules,
			@ForAll @net.jqwik.api.constraints.IntRange(min = 1, max = 4) int conditions) {
		Rule created = rule(100L, 0, conditions);

		List<Rule> ordered = RuleOrder.sorted(RuleOrder.onTop(rules, created));

		assertThat(ordered).hasSize(rules.size() + 1);
		for (Rule other : rules) {
			if (other.when().specificity() == created.when().specificity()) {
				assertThat(RuleOrder.precedes(ordered.stream().filter(r -> r.id() == 100L).findFirst().orElseThrow(),
						ordered.stream().filter(r -> r.id().equals(other.id())).findFirst().orElseThrow())).isTrue();
			}
		}
	}
}
