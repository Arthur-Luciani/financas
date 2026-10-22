package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.rule.Direction;

/** Como a regra e o favorecido do app antigo aparecem no relatório da migração. */
class V0LabelsTest {

	private static V0Rule rule(String title, String counterpartyText, String descriptionText) {
		return new V0Rule(5, 1, true, null, null, counterpartyText, null, descriptionText, Set.of(), Direction.OUT,
				null, null, null, null, title, null, false);
	}

	@Test
	void aRuleIsLabeledByItsNameThenTheCounterpartyTextThenTheDescriptionText() {
		assertThat(rule("Futebol", "BELTRANO", "PIX").label()).isEqualTo("Regra 5 (Futebol)");
		assertThat(rule(null, "BELTRANO", "PIX").label()).isEqualTo("Regra 5 (BELTRANO)");
		assertThat(rule(null, null, "PIX").label()).isEqualTo("Regra 5 (PIX)");
		assertThat(rule(null, null, null).label()).isEqualTo("Regra 5");
	}

	@Test
	void aPayeeIsLabeledByItsNicknameThenItsFirstNameThenItsId() {
		assertThat(new V0Payee(3, "Beltrano", null, false, List.of("BELTRANO AUGUSTO")).label())
			.isEqualTo("Favorecido Beltrano");
		assertThat(new V0Payee(3, null, null, false, List.of("BELTRANO AUGUSTO", "OUTRO")).label())
			.isEqualTo("Favorecido BELTRANO AUGUSTO");
		assertThat(new V0Payee(3, null, null, false, List.of()).label()).isEqualTo("Favorecido #3");
	}
}
