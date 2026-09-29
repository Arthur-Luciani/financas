package dev.financas.domain.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class CounterpartyTest {

	@Test
	void keyIgnoresCaseAccentsAndPunctuation() {
		assertThat(Counterparty.key("Beltrano  Augusto Ávila")).isEqualTo("BELTRANO AUGUSTO AVILA");
		assertThat(Counterparty.key("ZP* MARVERDE")).isEqualTo(Counterparty.key("ZP. MARVERDE"));
		assertThat(Counterparty.key("PIX Marketplace")).isEqualTo("PIX MARKETPLACE");
		assertThat(Counterparty.key("  ")).isNull();
		assertThat(Counterparty.key(null)).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Maria Aparecida da Silva", "CARLOS EDUARDO SANTOS", "Ana Souza" })
	void namesLookLikePeople(String name) {
		assertThat(Counterparty.looksLikePerson(Counterparty.key(name))).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "UBER DO BRASIL TECNOLOGIA", "INGRESSO COM LTDA", "PARK CENTRO EMPREENDIMENT",
			"ZAMP S A", "PIX Marketplace", "12345678Otavio", "PRIMOR SUPERMERCA", "AuroraVilanova" })
	void companiesDoNotLookLikePeople(String name) {
		assertThat(Counterparty.looksLikePerson(Counterparty.key(name))).isFalse();
	}

	@Test
	void marketplaceIsGeneric() {
		assertThat(Counterparty.isGeneric(Counterparty.key("PIX Marketplace"))).isTrue();
		assertThat(Counterparty.isGeneric(Counterparty.key("UBER DO BRASIL TECNOLOGIA"))).isFalse();
	}
}
