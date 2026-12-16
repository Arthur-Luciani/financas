package dev.financas.classification.domain.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CompanyTest {

	private static Company company(String trade, String legal, String cnae) {
		return new Company("00000000000191", trade, legal, cnae);
	}

	@Test
	void displayNameUsesTheTradeNameThenTheLegalName() {
		assertThat(company("CANTINA DO PORTO", "PORTO ALIMENTOS LTDA", "5611203").displayName())
			.isEqualTo("Cantina do Porto");
		assertThat(company(null, "PORTO ALIMENTOS LTDA", "5611203").displayName()).isEqualTo("Porto Alimentos Ltda");
		assertThat(company("  ", "PORTO ALIMENTOS LTDA", "5611203").displayName()).isEqualTo("Porto Alimentos Ltda");
	}

	@Test
	void theDisplayNameComesFromTheColumnsAlone() {
		assertThat(Company.displayName("CANTINA DO PORTO", "PORTO ALIMENTOS LTDA")).isEqualTo("Cantina do Porto");
		assertThat(Company.displayName(null, " PORTO ALIMENTOS LTDA ")).isEqualTo("Porto Alimentos Ltda");
		assertThat(Company.displayName("  ", "PORTO ALIMENTOS LTDA")).isEqualTo("Porto Alimentos Ltda");
		assertThat(Company.displayName("CANTINA", null)).isEqualTo("Cantina");
		assertThat(Company.displayName(null, null)).isNull();
		assertThat(Company.displayName(null, "  ")).isNull();
	}

	@Test
	void cnaeClassIsTheFirstFiveDigits() {
		assertThat(company(null, "X", "5611203").cnaeClass()).isEqualTo("56112");
		assertThat(company(null, "X", "5611201").cnaeClass()).isEqualTo("56112");
		assertThat(company(null, "X", null).cnaeClass()).isEmpty();
	}

	@Test
	void refusesACnpjWithoutFourteenDigits() {
		assertThatThrownBy(() -> new Company("123", null, "X", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Company("1234567800019*", null, "X", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void refusesACnaeThatIsNotSevenDigits() {
		assertThatThrownBy(() -> company(null, "X", "56112")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void requiresALegalName() {
		assertThatThrownBy(() -> company(null, " ", "5611203")).isInstanceOf(IllegalArgumentException.class);
	}
}
