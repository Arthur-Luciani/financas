package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

	@ParameterizedTest
	@ValueSource(strings = { "Maria Aparecida da Silva", "CARLOS EDUARDO SANTOS", "Ana Souza" })
	void namesLookLikePeople(String name) {
		assertThat(CounterpartyNames.looksLikePerson(CounterpartyNames.key(name))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "UBER DO BRASIL TECNOLOGIA", "INGRESSO COM LTDA", "REK PARKING EMPREENDIMENT",
			"ZAMP S A", "PIX Marketplace", "12345678Otavio", "PRIMOR SUPERMERCA", "AuroraVilanova" })
	void companiesDoNotLookLikePeople(String name) {
		assertThat(CounterpartyNames.looksLikePerson(CounterpartyNames.key(name))).isFalse();
	}


	@Test
	void thePersonTypeFromTheSourceComesFirstAndTheHeuristicIsThePlanB() {
		assertThat(CounterpartyNames.isPerson(PersonType.COMPANY, "Ana Souza")).isFalse();
		assertThat(CounterpartyNames.isPerson(PersonType.INDIVIDUAL, "UBER DO BRASIL TECNOLOGIA")).isTrue();
		assertThat(CounterpartyNames.isPerson(null, "Ana Souza")).isTrue();
		assertThat(CounterpartyNames.isPerson(null, "PRIMOR SUPERMERCA")).isFalse();
		assertThat(CounterpartyNames.isPerson(null, null)).isFalse();
	}

	@Test
	void aCutNameLooksLikeTheLongerOneWhenTheCutIsLongEnough() {
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA DIAS LIM", "ROSANA APARECIDA DIAS LIMA")).isTrue();
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA", "ROSANA APARECIDA DIAS LIMA")).isFalse();
		assertThat(CounterpartyNames.truncationOf("ROSANA APARECIDA DIAS LIMA", "ROSANA APARECIDA DIAS LIMA"))
			.isFalse();
	}

	@Test
	void aPersonHasBetweenTwoAndSixWordsOfLetters() {
		assertThat(CounterpartyNames.looksLikePerson("ANA")).isFalse();
		assertThat(CounterpartyNames.looksLikePerson("ANA SOUZA")).isTrue();
		assertThat(CounterpartyNames.looksLikePerson("ANA MARIA DA SILVA DOS SANTOS")).isTrue();
		assertThat(CounterpartyNames.looksLikePerson("ANA MARIA DA SILVA DOS SANTOS LIMA")).isFalse();
		assertThat(CounterpartyNames.looksLikePerson("ANA SOUZA SA")).isFalse();
	}

	@Test
	void aCompanyMarkerOnlyCountsAsAWholeWordOrAsAPrefixOfFiveLettersOrMore() {
		assertThat(CounterpartyNames.looksLikePerson("ANA LTDA")).isFalse();
		assertThat(CounterpartyNames.looksLikePerson("ANA SUPERMERCADO")).isFalse();
		assertThat(CounterpartyNames.looksLikePerson("ANA SOUZAS")).isTrue();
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
