package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.migration.PayeePlan.Create;
import dev.financas.boot.domain.migration.PayeePlan.Reuse;
import dev.financas.boot.domain.migration.PayeePlan.Skip;

class PayeePlanTest {

	@Test
	void withEveryNameFreeTheOldPayeeIsCreated() {
		assertThat(PayeePlan.of(payee("A", "B"), Map.of())).isEqualTo(new Create(List.of("A", "B"), List.of()));
	}

	@Test
	void whenTheCofreAlreadyHasThePayeeItIsReused() {
		// o usuário recriou o favorecido no Cofre com o mesmo nome
		assertThat(PayeePlan.of(payee("CICLANO FERREIRA"), Map.of("CICLANO FERREIRA", 2L))).isEqualTo(new Reuse(2, List.of()));
	}

	@Test
	void theNamesThatAreMissingGoToTheReusedPayee() {
		assertThat(PayeePlan.of(payee("A", "B", "C"), Map.of("B", 2L))).isEqualTo(new Reuse(2, List.of("A", "C")));
	}

	@Test
	void namesOfDifferentPayeesOfTheCofreAreLeftWithThemAndTheRestIsCreated() {
		assertThat(PayeePlan.of(payee("A", "B", "C"), Map.of("A", 2L, "B", 3L)))
			.isEqualTo(new Create(List.of("C"), List.of("A", "B")));
	}

	@Test
	void withoutFreeNamesAndWithDifferentOwnersNothingIsMigrated() {
		assertThat(PayeePlan.of(payee("A", "B"), Map.of("A", 2L, "B", 3L))).isEqualTo(new Skip(List.of("A", "B")));
	}

	private static V0Payee payee(String... names) {
		return new V0Payee(1, null, null, false, List.of(names));
	}
}
