package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.PersonType;

class CounterpartyNamesTest {

	@Test
	void keyIgnoresCaseAccentsAndPunctuation() {
		assertThat(CounterpartyNames.key("Beltrano  Augusto Ávila")).isEqualTo("BELTRANO AUGUSTO AVILA");
		assertThat(CounterpartyNames.key("ZP* MARVERDE")).isEqualTo(CounterpartyNames.key("ZP. MARVERDE"));
		assertThat(CounterpartyNames.key("PIX Marketplace")).isEqualTo("PIX MARKETPLACE");
		assertThat(CounterpartyNames.key("  ")).isNull();
		assertThat(CounterpartyNames.key("*-*")).isNull();
		assertThat(CounterpartyNames.key(null)).isNull();
	}

	@Test
	void onlyThePersonTypeFromTheSourceDecidesAndUnknownCountsAsAPerson() {
		assertThat(CounterpartyNames.isPerson(PersonType.COMPANY)).isFalse();
		assertThat(CounterpartyNames.isPerson(PersonType.INDIVIDUAL)).isTrue();
		assertThat(CounterpartyNames.isPerson(null)).isTrue();
	}

	@Test
	void aCutNameLooksLikeTheLongerOneWhenTheCutIsLongEnough() {
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA DIAS LIM", "ROSANA APARECIDA DIAS LIMA")).isTrue();
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA", "ROSANA APARECIDA DIAS LIMA")).isFalse();
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA DIAS LIMA", "ROSANA APARECIDA DIAS LIMA"))
			.isFalse();
	}

	@Test
	void theTruncationLimitIsInclusive() {
		String longer = "ABCDEFGHIJKLMNOPQRSTU";
		assertThat(CounterpartyNames.truncationOf("ABCDEFGHIJKLMNOPQRST", longer)).isTrue();
		assertThat(CounterpartyNames.truncationOf("ABCDEFGHIJKLMNOPQRS", longer)).isFalse();
		assertThat(CounterpartyNames.truncationOf("ABCDEFGHIJKLMNOPQRSX", longer)).isFalse();
	}

	@Test
	void theCommonStartStopsAtTheShorterNameAndDropsTheTrailingSpace() {
		assertThat(CounterpartyNames.commonStart("AURORA", "AURORA")).isEqualTo("AURORA");
		assertThat(CounterpartyNames.commonStart("AURORA", "AURORAVILA")).isEqualTo("AURORA");
		assertThat(CounterpartyNames.commonStart("AURORAVILA", "AURORA")).isEqualTo("AURORA");
		assertThat(CounterpartyNames.commonStart("AURORA VILA", "AURORA LAGO")).isEqualTo("AURORA");
		assertThat(CounterpartyNames.commonStart("ABC", "XYZ")).isEmpty();
	}
}
