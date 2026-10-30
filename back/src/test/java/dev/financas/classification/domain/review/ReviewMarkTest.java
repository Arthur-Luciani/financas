package dev.financas.classification.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class ReviewMarkTest {

	@Test
	void theChosenOneDecidedWithItself() {
		ReviewMark chosen = ReviewMark.chosen(7, true);

		assertThat(chosen).isEqualTo(new ReviewMark(7, 7, true));
		assertThat(chosen.isChosen()).isTrue();
	}

	@Test
	void theOnesThatLeftAlongPointToTheChosenOne() {
		ReviewMark along = ReviewMark.chosen(7, true).along(9);

		assertThat(along).isEqualTo(new ReviewMark(9, 7, true));
		assertThat(along.isChosen()).isFalse();
	}

	@Test
	void theChosenOneIsOnlyThisOrAlwaysForThePayeeAsDecided() {
		assertThat(ReviewMark.chosen(7, false).how()).isEqualTo(ReviewMark.How.ONLY_THIS);
		assertThat(ReviewMark.chosen(7, true).how()).isEqualTo(ReviewMark.How.PAYEE);
	}

	@Test
	void theOnesThatLeftAlongSayIt() {
		assertThat(ReviewMark.chosen(7, true).along(9).how()).isEqualTo(ReviewMark.How.ALONG);
	}

	@Test
	void onlyThisTakesNoOneAlong() {
		assertThatThrownBy(() -> ReviewMark.chosen(7, false).along(9)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theIdsArePositive() {
		assertThatThrownBy(() -> new ReviewMark(0, 7, true)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ReviewMark(7, -1, true)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theOnesDecidedWithTheSameChosenOneAreTheSameDecision() {
		ReviewMark chosen = ReviewMark.chosen(7, true);

		assertThat(chosen.sameDecision(chosen.along(9))).isTrue();
		assertThat(chosen.along(9).sameDecision(chosen.along(11))).isTrue();
		assertThat(chosen.sameDecision(ReviewMark.chosen(9, true))).isFalse();
	}

	@Test
	void editingToAlwaysMakesThisTheChosenOneAndTheOnesThatWentPointToIt() {
		List<ReviewMark> marks = ReviewMark.edited(9, true, List.of(7L, 11L));

		assertThat(marks).containsExactly(new ReviewMark(9, 9, true), new ReviewMark(7, 9, true),
				new ReviewMark(11, 9, true));
	}

	@Test
	void editingToOnlyThisMakesThisTheChosenOneAlone() {
		assertThat(ReviewMark.edited(9, false, List.of())).containsExactly(new ReviewMark(9, 9, false));
	}

	@Test
	void editingToOnlyThisTakesNoOneAlong() {
		assertThatThrownBy(() -> ReviewMark.edited(9, false, List.of(7L))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theEditedOneDoesNotGoAlongWithItself() {
		assertThat(ReviewMark.edited(9, true, List.of(9L, 7L))).containsExactly(new ReviewMark(9, 9, true),
				new ReviewMark(7, 9, true));
	}

	@Test
	void theChosenOneByARuleSaysItAndTakesTheOthersAlong() {
		ReviewMark chosen = ReviewMark.chosenByRule(7);

		assertThat(chosen.isChosen()).isTrue();
		assertThat(chosen.remembered()).isTrue();
		assertThat(chosen.how()).isEqualTo(ReviewMark.How.RULE);
		assertThat(chosen.along(9).how()).isEqualTo(ReviewMark.How.ALONG);
		assertThat(chosen.along(9).byRule()).isTrue();
		assertThat(chosen.sameDecision(chosen.along(9))).isTrue();
	}

	@Test
	void aRuleIsAlwaysRemembered() {
		assertThatThrownBy(() -> new ReviewMark(7, 7, false, true)).isInstanceOf(IllegalArgumentException.class);
	}
}
