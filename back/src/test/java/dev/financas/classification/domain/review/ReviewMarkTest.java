package dev.financas.classification.domain.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.ClassificationSource;

class ReviewMarkTest {

	@Test
	void theChosenOneDecidedWithItself() {
		ReviewMark chosen = ReviewMark.chosen(7);

		assertThat(chosen).isEqualTo(new ReviewMark(7, 7));
		assertThat(chosen.isChosen()).isTrue();
	}

	@Test
	void theOnesThatLeftAlongPointToTheChosenOne() {
		ReviewMark along = ReviewMark.chosen(7).along(9);

		assertThat(along).isEqualTo(new ReviewMark(9, 7));
		assertThat(along.isChosen()).isFalse();
	}

	@Test
	void theChosenOneDecidedByHandIsOnlyThis() {
		assertThat(ReviewMark.chosen(7).how(ClassificationSource.MANUAL)).isEqualTo(ReviewMark.How.ONLY_THIS);
	}

	@Test
	void theChosenOneThatFollowsTheCadastroIsAlwaysForThePayee() {
		assertThat(ReviewMark.chosen(7).how(ClassificationSource.AUTO)).isEqualTo(ReviewMark.How.PAYEE);
		assertThat(ReviewMark.chosen(7).how(ClassificationSource.RULE)).isEqualTo(ReviewMark.How.PAYEE);
	}

	@Test
	void theOnesThatLeftAlongSayItWhateverClassifiedThem() {
		for (ClassificationSource source : ClassificationSource.values()) {
			assertThat(ReviewMark.chosen(7).along(9).how(source)).isEqualTo(ReviewMark.How.ALONG);
		}
	}

	@Test
	void theIdsArePositive() {
		assertThatThrownBy(() -> new ReviewMark(0, 7)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ReviewMark(7, -1)).isInstanceOf(IllegalArgumentException.class);
	}
}
