package dev.financas.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.domain.payee.PayeeRule.Direction;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

class PayeeRuleTest {

	private static final Instant NOW = Instant.parse("2026-09-29T12:00:00Z");
	private static final long HOBBIES = 6;
	private static final long PESSOAS = 9;

	@Test
	void footballIsExactlyFiftyFiveAndBarbecueFallsBackToTheDefault() {
		Payee beltrano = Payee.createFor("BELTRANO", NOW)
			.withNickname("Beltrano", NOW)
			.withDefaultCategory(PESSOAS, NOW)
			.withRuleFirst(PayeeRule.exactly(pix("-55.00"), "Futebol", HOBBIES), NOW);
		PayeeBook book = PayeeBook.of(List.of(beltrano));

		assertThat(book.nameOf(pix("-55.00")).name()).isEqualTo("Futebol");
		assertThat(book.nameOf(pix("-55.00")).source()).isEqualTo(PayeeBook.NameSource.RULE);
		assertThat(beltrano.categoryFor(pix("-55.00"), 11)).isEqualTo(HOBBIES);

		// churrasco: nao casa, fica com o padrao
		assertThat(book.nameOf(pix("-120.00")).name()).isEqualTo("Beltrano");
		assertThat(beltrano.categoryFor(pix("-120.00"), 11)).isEqualTo(PESSOAS);
		// 55 recebido (ele pagando de volta) nao e o futebol
		assertThat(book.nameOf(pix("55.00")).name()).isEqualTo("Beltrano");
	}

	@Test
	void salaryRangeAndDescription() {
		PayeeRule range = new PayeeRule(Direction.IN, new BigDecimal("3500"), new BigDecimal("4500"), null, "Salário",
				null);
		PayeeRule byDescription = new PayeeRule(null, null, null, "ted conta salario", "Salário", null);

		assertThat(range.matches(ted("3500.00"))).isTrue();
		assertThat(range.matches(ted("1800.00"))).isFalse();
		assertThat(byDescription.matches(ted("1800.00"))).isTrue();
	}

	@Test
	void firstMatchingRuleWinsAndWhatItLacksComesFromTheDefault() {
		Payee payee = Payee.createFor("BELTRANO", NOW)
			.withDefaultCategory(PESSOAS, NOW)
			.withRules(List.of(new PayeeRule(Direction.OUT, new BigDecimal("50"), new BigDecimal("60"), null, "Futebol",
					null), new PayeeRule(Direction.OUT, null, null, null, "Outro", HOBBIES)), NOW);

		assertThat(payee.nameFor(pix("-55.00"))).isEqualTo("Futebol");
		// a primeira nao da categoria: vem a padrao, nao a da segunda regra
		assertThat(payee.categoryFor(pix("-55.00"), 11)).isEqualTo(PESSOAS);
	}

	@Test
	void ruleNeedsAConditionAndAResult() {
		assertThatThrownBy(() -> new PayeeRule(null, null, null, " ", "Futebol", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PayeeRule(Direction.OUT, null, null, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PayeeRule(null, new BigDecimal("60"), new BigDecimal("50"), null, "x", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void mergeKeepsBothRuleLists() {
		Payee a = Payee.createFor("A", NOW).withRuleFirst(PayeeRule.exactly(pix("-55.00"), "Futebol", null), NOW);
		Payee b = Payee.createFor("B", NOW).withRuleFirst(PayeeRule.exactly(pix("-10.00"), "Café", null), NOW);
		assertThat(a.merge(b, NOW).rules()).extracting(PayeeRule::title).containsExactly("Futebol", "Café");
		assertThat(a.withoutFirstRule(NOW).rules()).isEmpty();
	}

	@Test
	void groupKeyFollowsTheNamingRule() {
		Payee beltrano = Payee.reconstruct(3L, null, null, false, List.of("BELTRANO"),
				List.of(PayeeRule.exactly(pix("-55.00"), "Futebol", null)), NOW, NOW);
		PayeeBook book = PayeeBook.of(List.of(beltrano));
		assertThat(book.groupKeyOf(pix("-55.00"))).isEqualTo("payee:3:FUTEBOL");
		assertThat(book.groupKeyOf(pix("-120.00"))).isEqualTo("payee:3");
	}

	private static Transaction pix(String amount) {
		BigDecimal value = new BigDecimal(amount);
		boolean out = value.signum() < 0;
		return Transaction.reconstruct(1L, 1, 0, LocalDate.of(2026, 8, 5), null,
				out ? TransactionKind.PIX_SENT : TransactionKind.PIX_RECEIVED, out ? "PIX ENVIADO" : "PIX RECEBIDO",
				"Beltrano", null, value, null, null, false, null, null, null, NOW);
	}

	private static Transaction ted(String amount) {
		return Transaction.reconstruct(2L, 1, 1, LocalDate.of(2026, 8, 6), null, TransactionKind.TRANSFER_RECEIVED,
				"TED CONTA SALARIO", "FULANO", null, new BigDecimal(amount), null, null, false, null, null, null, NOW);
	}
}
