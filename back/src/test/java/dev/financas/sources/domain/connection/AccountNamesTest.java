package dev.financas.sources.domain.connection;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;

class AccountNamesTest {

	private static SourceAccount conta(String nome, String banco) {
		return new SourceAccount("c1", AccountKind.CHECKING, nome, banco, "0001/12345-6", BigDecimal.TEN);
	}

	@Test
	void theInstitutionNamesTheAccount() {
		assertThat(AccountNames.suggest(conta("Conta Corrente", "Santander"), List.of())).isEqualTo("Santander");
	}

	@Test
	void withoutInstitutionTheNameOfTheSourceIsUsed() {
		assertThat(AccountNames.suggest(conta("Conta Corrente", null), List.of())).isEqualTo("Conta Corrente");
		assertThat(AccountNames.suggest(conta(" ", " "), List.of())).isEqualTo("Conta corrente");
	}

	@Test
	void aTakenNameGetsANumberRegardlessOfCase() {
		assertThat(AccountNames.suggest(conta("Conta Corrente", "Santander"), List.of("santander", "Santander 2")))
			.isEqualTo("Santander 3");
	}

	@Test
	void theNameFitsTheLimitOfTheLedger() {
		String longo = "Banco Cooperativo de Crédito dos Servidores Públicos";

		assertThat(AccountNames.suggest(conta(null, longo), List.of())).hasSize(40);
		assertThat(AccountNames.suggest(conta(null, longo), List.of(longo.substring(0, 40)))).hasSize(40).endsWith(" 2");
	}

	@Test
	void theTriesAreTheNamesTheSuggestionTriesInOrder() {
		String longo = "Banco Cooperativo de Crédito dos Servidores Públicos";

		assertThat(AccountNames.tries(conta("Conta Corrente", "Santander"), 3)).containsExactly("Santander", "Santander 2",
				"Santander 3");
		assertThat(AccountNames.tries(conta(null, longo), 2)).containsExactly(longo.substring(0, 40),
				longo.substring(0, 38).strip() + " 2");
		// com as tentativas tomadas, a sugestão é a seguinte a elas
		assertThat(AccountNames.suggest(conta("Conta Corrente", "Santander"),
				AccountNames.tries(conta("Conta Corrente", "Santander"), 3)))
			.isEqualTo("Santander 4");
	}
}
