package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class V0AccountsTest {

	@Test
	void theStatementAccountMatchesTheTrackedAccountEndingWithItsNumber() {
		assertThat(V0Accounts.matches("santander:0001/00.123456-7", "01000123456-7")).isTrue();
	}

	@Test
	void theBranchIsNotPartOfTheComparison() {
		// o Pluggy não traz a agência na identificação: só o número da conta conta
		assertThat(V0Accounts.matches("santander:9999/00.123456-7", "01000123456-7")).isTrue();
	}

	@Test
	void anotherNumberDoesNotMatch() {
		assertThat(V0Accounts.matches("santander:0001/00.123456-8", "01000123456-7")).isFalse();
	}

	@Test
	void withoutIdentificationNothingMatches() {
		assertThat(V0Accounts.matches("santander:0001/00.123456-7", null)).isFalse();
		assertThat(V0Accounts.matches("santander:0001/00.123456-7", "  ")).isFalse();
	}

	@Test
	void anAccountWithoutBranchUsesAllItsDigits() {
		assertThat(V0Accounts.matches("santander:00.123456-7", "01000123456-7")).isTrue();
	}
}
