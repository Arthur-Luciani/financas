package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.migration.RuleTranslator.Skipped;
import dev.financas.boot.domain.migration.RuleTranslator.Targets;
import dev.financas.boot.domain.migration.RuleTranslator.Translated;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.transaction.Channel;

class RuleTranslatorTest {

	private static final long NOT_SPENDING = 11;

	private static final long INCOME = 900;

	private final Targets targets = new Targets(Map.of(1L, 101L, 12L, 112L), Set.of(NOT_SPENDING), INCOME,
			Map.of(7L, 307L));

	@Test
	void conditionsAndActionsAreCarriedOver() {
		V0Rule old = new V0Rule(5, 2, true, 7L, "CONTAINS", "POSTO", "IS", "COMPRA CARTAO", Set.of(Channel.DEBIT),
				Direction.OUT, new BigDecimal("10.00"), new BigDecimal("300.00"), 1, 10, "Combustível", 12L, true);

		Rule rule = translated(old).rule();

		Rule.Conditions when = rule.when();
		assertThat(when.payeeId()).isEqualTo(307L);
		assertThat(when.counterparty()).isEqualTo(TextMatch.of(TextMatch.Op.CONTAINS, "POSTO"));
		assertThat(when.description()).isEqualTo(TextMatch.of(TextMatch.Op.IS, "COMPRA CARTAO"));
		assertThat(when.channels()).containsExactly(Channel.DEBIT);
		assertThat(when.direction()).isEqualTo(Direction.OUT);
		assertThat(when.amountMin()).isEqualByComparingTo("10.00");
		assertThat(when.amountMax()).isEqualByComparingTo("300.00");
		assertThat(when.dayMin()).isEqualTo(1);
		assertThat(when.dayMax()).isEqualTo(10);
		assertThat(rule.then().title()).isEqualTo("Combustível");
		assertThat(rule.then().counterAccountId()).isEqualTo(112L);
		assertThat(rule.then().extraordinary()).isTrue();
		assertThat(rule.enabled()).isTrue();
		assertThat(translated(old).note()).isNull();
	}

	@Test
	void aDisabledRuleStaysDisabled() {
		V0Rule old = new V0Rule(5, 0, false, null, "CONTAINS", "UBER", null, null, Set.of(), null, null, null, null,
				null, null, 1L, false);

		assertThat(translated(old).rule().enabled()).isFalse();
	}

	@Test
	void notSpendingOnAnIncomingRuleBecomesIncome() {
		V0Rule old = rule(7L, null, null, Direction.IN, null, NOT_SPENDING);

		Translated translated = translated(old);

		assertThat(translated.rule().then().counterAccountId()).isEqualTo(INCOME);
		assertThat(translated.note()).isEqualTo("a categoria \"Não é gasto\" virou \"Receitas\"");
	}

	@Test
	void notSpendingOnAnOutgoingRuleKeepsOnlyTheOtherActions() {
		V0Rule old = rule(null, "CONTAINS", "XYZ", Direction.OUT, "Xyz", NOT_SPENDING);

		Translated translated = translated(old);

		assertThat(translated.rule().then().counterAccountId()).isNull();
		assertThat(translated.rule().then().title()).isEqualTo("Xyz");
		assertThat(translated.note()).isEqualTo("perdeu a categoria \"Não é gasto\" (só vale para entradas)");
	}

	@Test
	void notSpendingAsTheOnlyActionOfAnOutgoingRuleIsLeftOut() {
		V0Rule old = rule(null, "STARTS_WITH", "TARIFA", Direction.OUT, null, NOT_SPENDING);

		assertThat(RuleTranslator.translate(old, targets)).isEqualTo(
				new Skipped("só dava a categoria \"Não é gasto\", que não existe mais, a uma saída"));
	}

	@Test
	void aRuleOfAPayeeThatWasNotMigratedIsLeftOut() {
		V0Rule old = rule(8L, null, null, Direction.OUT, "Algo", null);

		assertThat(RuleTranslator.translate(old, targets))
			.isEqualTo(new Skipped("o favorecido da condição não foi migrado"));
	}

	@Test
	void aRuleTheNewDomainRefusesIsLeftOutWithTheReason() {
		// "contém" com menos de 3 letras: o domínio novo recusa
		V0Rule old = rule(null, "CONTAINS", "AB", Direction.OUT, "Ab", null);

		assertThat(RuleTranslator.translate(old, targets)).isInstanceOf(Skipped.class);
	}

	private Translated translated(V0Rule old) {
		return (Translated) RuleTranslator.translate(old, targets);
	}

	private static V0Rule rule(Long payeeId, String counterpartyOp, String counterpartyText, Direction direction,
			String title, Long categoryId) {
		return new V0Rule(5, 0, true, payeeId, counterpartyOp, counterpartyText, null, null, Set.of(), direction, null,
				null, null, null, title, categoryId, false);
	}

	@Test
	void aRuleOfACategoryThatWasNotMigratedIsLeftOut() {
		V0Rule old = rule(null, "CONTAINS", "XYZ", Direction.OUT, "Xyz", 99L);

		assertThat(RuleTranslator.translate(old, targets)).isEqualTo(new Skipped("a categoria dela não foi migrada"));
	}
}
