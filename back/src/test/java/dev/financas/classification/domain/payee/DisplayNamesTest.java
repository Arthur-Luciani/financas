package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DisplayNamesTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "MERCADO|Mercado", "PADARIA DO ZE|Padaria do Ze",
			"CASA DAS FLORES E PLANTAS|Casa das Flores e Plantas", "DE LA ROSA|De La Rosa", "E COMPANHIA|E Companhia",
			"COCA-COLA BRASIL|Coca-Cola Brasil", "  MERCADO   BOM  PRECO |Mercado Bom Preco" })
	void capitalizesEachWordAndKeepsConnectivesLowercase(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "XP INVESTIMENTOS|XP Investimentos", "BB SEGUROS|BB Seguros",
			"ZP* MARVERDE|ZP* Marverde", "BANCO BTG|Banco BTG" })
	void shortWordsWithoutVowelsStayUppercase(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "PADARIA CENTRAL LTDA|Padaria Central Ltda", "ZAMP S A|Zamp S A",
			"ZAMP S/A|Zamp S/A", "CARLOS SILVA ME|Carlos Silva ME", "LOJA DO JOAO EIRELI|Loja do Joao Eireli",
			"DISTRIBUIDORA SA|Distribuidora SA" })
	void corporateSuffixes(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "JOSÉ DA CONCEIÇÃO|José da Conceição", "ÁGUA E LUZ|Água e Luz",
			"AÇAÍ DO ÓSCAR|Açaí do Óscar", "D'AVILA SILVA|D'Avila Silva" })
	void keepsAccents(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "99 POP|99 Pop", "7ELEVEN LOJA|7ELEVEN Loja", "PAG*JOSE|Pag*Jose" })
	void wordsWithDigitsKeepTheirLetters(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "iFood|iFood", "Mercado Bom Preço|Mercado Bom Preço", "Mercado BOM|Mercado BOM",
			"mercado|mercado" })
	void namesAlreadyInMixedCaseStayAsTheyCame(String name, String expected) {
		assertThat(DisplayNames.of(name)).isEqualTo(expected);
	}

	@Test
	void namesWithoutLettersAndEmptyOnesStayAsTheyCame() {
		assertThat(DisplayNames.of("123 456")).isEqualTo("123 456");
		assertThat(DisplayNames.of("")).isEmpty();
		assertThat(DisplayNames.of(null)).isNull();
	}

	@Test
	void onlyNamesAllInUppercaseChange() {
		assertThat(DisplayNames.changes("MERCADO")).isTrue();
		assertThat(DisplayNames.changes("Mercado")).isFalse();
		assertThat(DisplayNames.changes("XP")).isFalse();
		assertThat(DisplayNames.changes(null)).isFalse();
	}

	@Test
	void doesNotChangeTheComparisonKey() {
		assertThat(CounterpartyNames.key(DisplayNames.of("PADARIA DO ZÉ LTDA")))
			.isEqualTo(CounterpartyNames.key("PADARIA DO ZÉ LTDA"));
	}
}
