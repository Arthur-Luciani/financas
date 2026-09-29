package dev.financas.application.payee;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ListPayeesUseCaseTest {

	@Test
	void suggestsOnlyLongPrefixesAsTruncatedNames() {
		// o Open Finance corta em 25 caracteres
		assertThat(ListPayeesUseCase.truncationOf("JESSICA MARIENA FANFA SOA", "JESSICA MARIENA FANFA SOARES")).isTrue();
		// prefixo curto demais: "JOAO SILVA" nao e "JOAO SILVA SANTOS" cortado
		assertThat(ListPayeesUseCase.truncationOf("JOAO SILVA", "JOAO SILVA SANTOS")).isFalse();
		assertThat(ListPayeesUseCase.truncationOf("JESSICA MARIENA FANFA SOA", "JESSICA MARIENA FANFA SOA")).isFalse();
	}
}
