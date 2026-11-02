package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class AmountInTextTest {

	private static boolean cites(String text, String value) {
		return AmountInText.cites(text, new BigDecimal(value));
	}

	@Test
	void findsTheValueInTheCommonSpellings() {
		assertThat(cites("Total: R$ 42,90", "42.90")).isTrue();
		assertThat(cites("Total R$42,90 no cartão", "42.90")).isTrue();
		assertThat(cites("Você pagou\n42,90", "42.90")).isTrue();
		assertThat(cites("Total: R$ 42,90.", "42.90")).isTrue();
	}

	@Test
	void findsValuesFromOneThousandWithAndWithoutTheSeparator() {
		assertThat(cites("Total R$ 1.169,99", "1169.99")).isTrue();
		assertThat(cites("Total R$ 1169,99", "1169.99")).isTrue();
	}

	@Test
	void doesNotFindAValueGluedToOtherDigits() {
		assertThat(cites("Total R$ 142,90", "42.90")).isFalse();
		assertThat(cites("Total R$ 42,901", "42.90")).isFalse();
		assertThat(cites("Total R$ 4.290,00", "290.00")).isFalse();
		assertThat(cites("Total R$ 1.142,90", "42.90")).isFalse();
	}

	@Test
	void doesNotFindAnotherValue() {
		assertThat(cites("Total: R$ 17,00", "42.90")).isFalse();
		assertThat(cites("", "42.90")).isFalse();
	}

	@Test
	void anExpenseValueIsUsedWithoutSign() {
		assertThat(cites("Total: R$ 42,90", "-42.90")).isTrue();
	}
}
