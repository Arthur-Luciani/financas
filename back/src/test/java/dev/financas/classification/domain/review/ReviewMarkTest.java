package dev.financas.classification.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
}
