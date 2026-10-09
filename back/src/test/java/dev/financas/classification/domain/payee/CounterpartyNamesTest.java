package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.PersonType;

class CounterpartyNamesTest {

	@Test
	void keyIgnoresCaseAccentsAndPunctuation() {
		assertThat(CounterpartyNames.key("Matheus  Henrique Ávila")).isEqualTo("MATHEUS HENRIQUE AVILA");
		assertThat(CounterpartyNames.key("ZP* BLUVERDE")).isEqualTo(CounterpartyNames.key("ZP. BLUVERDE"));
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
			"ZAMP S A", "PIX Marketplace", "62848363Daniel", "GIASSI SUPERMERCA", "NordenBlumenau" })
	void companiesDoNotLookLikePeople(String name) {
		assertThat(CounterpartyNames.looksLikePerson(CounterpartyNames.key(name))).isFalse();
	}

	@Test
	void marketplaceIsGeneric() {
		assertThat(CounterpartyNames.isGeneric(CounterpartyNames.key("PIX Marketplace"))).isTrue();
		assertThat(CounterpartyNames.isGeneric(CounterpartyNames.key("UBER DO BRASIL TECNOLOGIA"))).isFalse();
		assertThat(CounterpartyNames.isGeneric(null)).isFalse();
	}

	@Test
	void thePersonTypeFromTheSourceComesFirstAndTheHeuristicIsThePlanB() {
		assertThat(CounterpartyNames.isPerson(PersonType.COMPANY, "Ana Souza")).isFalse();
		assertThat(CounterpartyNames.isPerson(PersonType.INDIVIDUAL, "UBER DO BRASIL TECNOLOGIA")).isTrue();
		assertThat(CounterpartyNames.isPerson(null, "Ana Souza")).isTrue();
		assertThat(CounterpartyNames.isPerson(null, "GIASSI SUPERMERCA")).isFalse();
		assertThat(CounterpartyNames.isPerson(null, null)).isFalse();
	}

	@Test
	void aCutNameLooksLikeTheLongerOneWhenTheCutIsLongEnough() {
		assertThat(CounterpartyNames.truncationOf("JESSICA MARIENA FANFA SOA", "JESSICA MARIENA FANFA SOARES")).isTrue();
		assertThat(CounterpartyNames.truncationOf("JESSICA MARIENA", "JESSICA MARIENA FANFA SOARES")).isFalse();
		assertThat(CounterpartyNames.truncationOf("JESSICA MARIENA FANFA SOARES", "JESSICA MARIENA FANFA SOARES"))
			.isFalse();
	}
}
