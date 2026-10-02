package dev.financas.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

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
		Payee full = Payee.createFor("BELTRANO AUGUSTO PEREIRA", NOW).withNickname("Beltrano", NOW);
		Payee cut = Payee.createFor("BELTRANO AUGUSTO PEREIR", NOW).withNickname("Outro", NOW).withDefaultCategory(6L, NOW);

		Payee merged = full.merge(cut, NOW);

		assertThat(merged.aliases()).containsExactly("BELTRANO AUGUSTO PEREIR", "BELTRANO AUGUSTO PEREIRA");
		assertThat(merged.nickname()).isEqualTo("Beltrano");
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

	@Test
	void selfSendsOutflowsToNotSpendingAndKeepsDefaultForTheRest() {
		Payee me = Payee.createFor("FULANO DE TAL", NOW).withSelf(true, NOW).withDefaultCategory(3L, NOW);
		assertThat(me.categoryFor(tx("-100.00"), 11)).isEqualTo(11L);
		assertThat(me.categoryFor(tx("100.00"), 11)).isEqualTo(3L);
	}

	@Test
	void nameComesFromTitleThenNicknameThenStatement() {
		PayeeBook book = PayeeBook.of(List.of(Payee.reconstruct(1L, "Beltrano", null, false,
				List.of("FULANO DE TAL"), List.of(), NOW, NOW)));
		assertThat(book.nameOf(tx("-55.00")).name()).isEqualTo("Beltrano");
		assertThat(book.nameOf(tx("-55.00")).source()).isEqualTo(PayeeBook.NameSource.NICKNAME);
		assertThat(book.nameOf(tx("-55.00").withTitle("Churrasco")).name()).isEqualTo("Churrasco");
		assertThat(book.nameOf(tx("-55.00").withTitle("Churrasco")).payeeName()).isEqualTo("Beltrano");
		assertThat(PayeeBook.empty().nameOf(tx("-55.00")).name()).isEqualTo("Fulano de Tal");
	}

	private static Transaction tx(String amount) {
		BigDecimal value = new BigDecimal(amount);
		boolean out = value.signum() < 0;
		return Transaction.reconstruct(1L, 1, 0, LocalDate.of(2026, 8, 5), null,
				out ? TransactionKind.PIX_SENT : TransactionKind.PIX_RECEIVED, out ? "PIX ENVIADO" : "PIX RECEBIDO",
				"Fulano de Tal", null, value, null, null, false, null, null, null, NOW);
	}
}
