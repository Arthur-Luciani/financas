package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class V0AccountsTest {

	@Test
	void theOldAccountMatchesTheTrackedAccountEndingWithItsNumber() {
		assertThat(V0Accounts.matches("00.123456-7", "01000123456-7")).isTrue();
	}

	@Test
	void anotherNumberDoesNotMatch() {
		assertThat(V0Accounts.matches("00.123456-8", "01000123456-7")).isFalse();
	}

	@Test
	void withoutIdentificationNothingMatches() {
		assertThat(V0Accounts.matches("00.123456-7", null)).isFalse();
		assertThat(V0Accounts.matches("00.123456-7", "  ")).isFalse();
	}

	@Test
	void anAccountWithoutDigitsMatchesNothing() {
		assertThat(V0Accounts.matches("conta", "01000123456-7")).isFalse();
	}
}
