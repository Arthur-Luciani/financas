package dev.financas.classification.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.rule.TextMatch.Op;

class TextMatchTest {

	@Test
	void comparesByTheNormalizedKey() {
		assertThat(new TextMatch(Op.IS, "ted conta salário").matches("TED CONTA SALARIO")).isTrue();
		assertThat(new TextMatch(Op.CONTAINS, "Aurora").matches("AuroraVilanova")).isTrue();
		assertThat(new TextMatch(Op.STARTS_WITH, "uber").matches("UBER DO BRASIL")).isTrue();
		assertThat(new TextMatch(Op.STARTS_WITH, "brasil").matches("UBER DO BRASIL")).isFalse();
		assertThat(new TextMatch(Op.IS, "uber").matches(null)).isFalse();
	}

	@Test
	void ofBuildsTheConditionOnlyWithBothTheOperatorAndTheText() {
		assertThat(TextMatch.of(Op.IS, "Uber")).isEqualTo(new TextMatch(Op.IS, "Uber"));
		assertThat(TextMatch.of(Op.IS, null)).isNull();
		assertThat(TextMatch.of(Op.CONTAINS, "")).isNull();
	}

	@Test
	void partialMatchNeedsThreeLetters() {
		assertThatThrownBy(() -> new TextMatch(Op.CONTAINS, "ba"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Texto curto demais para \"contém\": use pelo menos 3 letras");
		assertThat(new TextMatch(Op.IS, "ba").text()).isEqualTo("BA");
	}

	@Test
	void needsText() {
		assertThatThrownBy(() -> new TextMatch(Op.IS, " - ")).isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Falta o texto da condição");
		assertThat(TextMatch.of(Op.IS, " ")).isNull();
		assertThat(TextMatch.of(null, "X")).isNull();
	}
}
