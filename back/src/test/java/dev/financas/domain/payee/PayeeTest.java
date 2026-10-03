package dev.financas.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class PayeeTest {

	private static final Instant NOW = Instant.parse("2026-09-29T12:00:00Z");

	@Test
	void genericPayeeCannotHaveDefaultCategory() {
		Payee marketplace = Payee.createFor("PIX MARKETPLACE", NOW);
		assertThatThrownBy(() -> marketplace.withDefaultCategory(1L, NOW))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void mergeKeepsOwnSettingsAndFillsTheRest() {
		Payee full = Payee.createFor("MATHEUS HENRIQUE RAYMUNDO", NOW).withNickname("Matheus", NOW);
		Payee cut = Payee.createFor("MATHEUS HENRIQUE RAYMUN", NOW).withNickname("Outro", NOW).withDefaultCategory(6L, NOW);

		Payee merged = full.merge(cut, NOW);

		assertThat(merged.aliases()).containsExactly("MATHEUS HENRIQUE RAYMUN", "MATHEUS HENRIQUE RAYMUNDO");
		assertThat(merged.nickname()).isEqualTo("Matheus");
		assertThat(merged.defaultCategoryId()).isEqualTo(6L);
	}

	@Test
	void absorbingGenericNameDropsDefaultCategory() {
		Payee payee = Payee.createFor("LOJA X", NOW).withDefaultCategory(7L, NOW).withAlias("PIX MARKETPLACE", NOW);
		assertThat(payee.defaultCategoryId()).isNull();
	}

	@Test
	void cannotSplitTheOnlyName() {
		Payee payee = Payee.createFor("LOJA X", NOW);
		assertThatThrownBy(() -> payee.withoutAlias("LOJA X", NOW)).isInstanceOf(IllegalArgumentException.class);
	}
}
