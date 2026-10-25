package dev.financas.classification.domain.rule;

import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.documento;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.nome;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;

class RuleTest {

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account esporte = umaCategoria("Esporte");

	private static final Long BELTRANO = 3L;

	private Entry pix(String valor, String nome) {
		return fato(corrente, valor, DIA, Channel.PIX, "PIX ENVIADO", nome(nome));
	}

	private static Rule.Actions conta(Account account) {
		return new Rule.Actions(null, account.id(), false);
	}

	@Nested
	class Conditions {

		@Test
		void specificityIsTheNumberOfConditionsFilledIn() {
			assertThat(Rule.Conditions.builder().payee(BELTRANO).build().specificity()).isEqualTo(1);
			assertThat(Rule.Conditions.builder().payee(BELTRANO).direction(Direction.OUT).build().specificity())
				.isEqualTo(2);
			assertThat(Rule.Conditions.builder()
				.payee(BELTRANO)
				.counterparty(new TextMatch(Op.CONTAINS, "BELTRANO"))
				.description(new TextMatch(Op.CONTAINS, "PIX"))
				.channels(Set.of(Channel.PIX, Channel.TED))
				.direction(Direction.OUT)
				.amount(new BigDecimal("10"), new BigDecimal("20"))
				.days(1, 5)
				.account(corrente.id())
				.document("12345678901")
				.build()
				.specificity()).isEqualTo(9);
		}

		@Test
		void specificityKnowsEveryConditionField() {
			// 11 campos = 9 condições (valor e dia contam um cada); campo novo pede mexer em specificity()
			assertThat(Rule.Conditions.class.getRecordComponents()).hasSize(11);
		}

		@Test
		void aRangeCountsAsOneConditionEvenWithBothEnds() {
			assertThat(Rule.Conditions.builder().amount(new BigDecimal("10"), null).build().specificity()).isEqualTo(1);
			assertThat(Rule.Conditions.builder().amount(new BigDecimal("10"), new BigDecimal("10")).build().specificity())
				.isEqualTo(1);
			assertThat(Rule.Conditions.builder().days(3, null).build().specificity()).isEqualTo(1);
			assertThat(Rule.Conditions.builder().days(3, 9).build().specificity()).isEqualTo(1);
		}

		@Test
		void needsAtLeastOne() {
			assertThatThrownBy(() -> Rule.Conditions.none())
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A regra precisa de pelo menos uma condição");
		}

		@Test
		void amountsAreUnsignedAndOrdered() {
			assertThatThrownBy(() -> Rule.Conditions.builder().amount(new BigDecimal("-1"), null).build())
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Valores da regra são sem sinal: use entrada/saída");
			assertThatThrownBy(() -> Rule.Conditions.builder().amount(new BigDecimal("10"), new BigDecimal("5")).build())
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("O valor mínimo da regra é maior que o máximo");
		}

		@Test
		void daysBetweenOneAndThirtyOneAndOrdered() {
			assertThatThrownBy(() -> Rule.Conditions.builder().days(0, 5).build())
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Dia do mês entre 1 e 31");
			assertThatThrownBy(() -> Rule.Conditions.builder().days(10, 5).build())
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("O primeiro dia é maior que o segundo");
		}

		@Test
		void theLimitsThemselvesAreAccepted() {
			assertThat(Rule.Conditions.builder().amount(BigDecimal.ZERO, BigDecimal.ZERO).build().amountMin())
				.isEqualByComparingTo("0");
			assertThat(Rule.Conditions.builder().amount(BigDecimal.TEN, BigDecimal.TEN).build().amountMax())
				.isEqualByComparingTo("10");
			assertThat(Rule.Conditions.builder().days(1, 1).build().dayMax()).isEqualTo(1);
			assertThat(Rule.Conditions.builder().days(31, 31).build().dayMin()).isEqualTo(31);
			assertThat(Rule.Conditions.builder().days(null, 31).build().dayMax()).isEqualTo(31);
			assertThat(Rule.Conditions.builder().days(1, null).build().dayMin()).isEqualTo(1);
		}

		@Test
		void aDayOutsideOneToThirtyOneIsRefusedInEitherEnd() {
			assertThatThrownBy(() -> Rule.Conditions.builder().days(32, null).build())
				.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> Rule.Conditions.builder().days(null, 32).build())
				.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> Rule.Conditions.builder().days(null, 0).build())
				.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> Rule.Conditions.builder().days(1, 0).build())
				.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> Rule.Conditions.builder().amount(null, new BigDecimal("-0.01")).build())
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void changingOneConditionKeepsTheOthers() {
			Rule.Conditions base = Rule.Conditions.builder().payee(BELTRANO).direction(Direction.OUT).build();

			Rule.Conditions withPayee = base.withPayee(4L);
			Rule.Conditions withName = base.withCounterparty(new TextMatch(Op.IS, "Beltrano"));

			assertThat(withPayee.payeeId()).isEqualTo(4L);
			assertThat(withPayee.direction()).isEqualTo(Direction.OUT);
			assertThat(withName.payeeId()).isEqualTo(BELTRANO);
			assertThat(withName.counterparty()).isEqualTo(new TextMatch(Op.IS, "Beltrano"));
			assertThat(withName.direction()).isEqualTo(Direction.OUT);
		}

		@Test
		void sameAmountWithAnotherScaleIsTheSameCondition() {
			assertThat(Rule.Conditions.builder().amount(new BigDecimal("55"), new BigDecimal("55")).build())
				.isEqualTo(Rule.Conditions.builder().amount(new BigDecimal("55.00"), new BigDecimal("55.0")).build());
		}

		@Test
		void documentIsNormalized() {
			assertThat(Rule.Conditions.builder().document("123.456.789-01").build().document()).isEqualTo("12345678901");
		}
	}

	@Nested
	class Actions {

		@Test
		void needsAtLeastOne() {
			assertThatThrownBy(() -> new Rule.Actions(" ", null, false))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A regra precisa dar um nome, uma categoria ou marcar fora da rotina");
		}

		@Test
		void aTitleOfExactlyTheLimitIsAccepted() {
			assertThat(new Rule.Actions("x".repeat(60), null, false).title()).hasSize(60);
		}

		@Test
		void titleIsLimited() {
			assertThatThrownBy(() -> new Rule.Actions("x".repeat(61), null, false))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Nome com no máximo 60 caracteres");
		}
	}

	@Nested
	class Matching {

		@Test
		void footballIsExactlyFiftyFiveOutToBeltrano() {
			Rule futebol = Rule.exactly(BELTRANO, pix("-55.00", "Beltrano"), "Futebol", esporte.id(), false);

			assertThat(futebol.matches(pix("-55.00", "Beltrano"), BELTRANO)).isTrue();
			assertThat(futebol.matches(pix("-120.00", "Beltrano"), BELTRANO)).isFalse();
			// ele pagando de volta não é o futebol
			assertThat(futebol.matches(pix("55.00", "Beltrano"), BELTRANO)).isFalse();
			assertThat(futebol.matches(pix("-55.00", "Outro"), 4L)).isFalse();
			assertThat(futebol.matches(pix("-55.00", "Outro"), null)).isFalse();
		}

		@Test
		void amountAndDayBoundariesAreInclusive() {
			Rule rule = rule(Rule.Conditions.builder()
				.amount(new BigDecimal("50"), new BigDecimal("60"))
				.days(5, 15));
			java.util.function.BiFunction<String, Integer, Boolean> matches = (valor, dia) -> rule
				.matches(fato(corrente, valor, DIA.withDayOfMonth(dia), Channel.PIX, "PIX", null), null);

			assertThat(matches.apply("-50.00", 5)).isTrue();
			assertThat(matches.apply("-60.00", 15)).isTrue();
			assertThat(matches.apply("-49.99", 10)).isFalse();
			assertThat(matches.apply("-60.01", 10)).isFalse();
			assertThat(matches.apply("-55.00", 4)).isFalse();
			assertThat(matches.apply("-55.00", 16)).isFalse();
		}

		@Test
		void aConditionHoldsOnlyForTheFactsOfThatAccountAndChannelsListed() {
			Rule byAccount = rule(Rule.Conditions.builder().account(corrente.id()));
			Rule byChannel = rule(Rule.Conditions.builder().channels(Set.of(Channel.PIX, Channel.TED)));
			Entry onSavings = fato(poupanca, "-1.00", DIA, Channel.PIX, "PIX", null);

			assertThat(byAccount.matches(pix("-1.00", "X"), null)).isTrue();
			assertThat(byAccount.matches(onSavings, null)).isFalse();
			assertThat(byChannel.matches(onSavings, null)).isTrue();
			assertThat(byChannel.matches(fato(corrente, "-1.00", DIA, Channel.FEE, "TARIFA", null), null)).isFalse();
		}

		@Test
		void aDescriptionThatDoesNotMatchRefusesTheFact() {
			Rule rule = rule(Rule.Conditions.builder().description(new TextMatch(Op.IS, "PIX ENVIADO")));

			assertThat(rule.matches(pix("-1.00", "X"), null)).isTrue();
			assertThat(rule.matches(fato(corrente, "-1.00", DIA, Channel.PIX, "OUTRA COISA", null), null)).isFalse();
		}

		@Test
		void theDirectionFollowsTheSignOfTheSmallestAmount() {
			assertThat(Direction.of(fato(corrente, "0.01", DIA, Channel.PIX, "PIX", null))).isEqualTo(Direction.IN);
			assertThat(Direction.of(fato(corrente, "-0.01", DIA, Channel.PIX, "PIX", null))).isEqualTo(Direction.OUT);
		}

		@Test
		void disabledMatchesNothing() {
			Rule rule = new Rule(1L, 1, false, Rule.Conditions.builder().direction(Direction.OUT).build(), conta(esporte));
			assertThat(rule.matches(pix("-55.00", "Beltrano"), null)).isFalse();
		}

		@Test
		void counterpartyNameIsContainsStartsWith() {
			Entry aurora = pix("-40.00", "AuroraVilanova");

			assertThat(rule(Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "aurora")))
				.matches(aurora, null)).isTrue();
			assertThat(rule(Rule.Conditions.builder().counterparty(new TextMatch(Op.STARTS_WITH, "AURORA")))
				.matches(aurora, null)).isTrue();
			assertThat(rule(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "AURORA")))
				.matches(aurora, null)).isFalse();
			assertThat(rule(Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "VILANOVA")))
				.matches(fato(corrente, "-1.00", DIA, Channel.PIX, null, null), null)).isFalse();
		}

		@Test
		void descriptionChannelAndDayOfTheMonth() {
			Entry salario = fato(corrente, "4100.00", DIA.withDayOfMonth(5), Channel.TED, "TED CONTA SALARIO",
					nome("JOAQUIM"));
			Rule rule = rule(Rule.Conditions.builder()
				.description(new TextMatch(Op.IS, "ted conta salário"))
				.channels(Set.of(Channel.TED))
				.direction(Direction.IN)
				.amount(new BigDecimal("3500"), new BigDecimal("4500"))
				.days(1, 10));

			assertThat(rule.matches(salario, null)).isTrue();
			assertThat(rule.matches(fato(corrente, "4100.00", DIA.withDayOfMonth(15), Channel.TED, "TED CONTA SALARIO",
					null), null)).isFalse();
			assertThat(rule.matches(fato(corrente, "4100.00", DIA.withDayOfMonth(5), Channel.PIX, "TED CONTA SALARIO",
					null), null)).isFalse();
		}

		@Test
		void aFactWithoutChannelDoesNotMatchAChannelCondition() {
			// o saldo de abertura e o lançamento que a fonte não diz o meio
			Rule rule = rule(Rule.Conditions.builder().channels(Set.of(Channel.PIX)));

			assertThat(rule.matches(fato(corrente, "-10.00", DIA, null, "ALGO", null), null)).isFalse();
		}

		@Test
		void accountOfTheFact() {
			Rule rule = rule(Rule.Conditions.builder().account(poupanca.id()));

			assertThat(rule.matches(fato(poupanca, "0.57", DIA, Channel.YIELD, "RENDIMENTO", null), null)).isTrue();
			assertThat(rule.matches(fato(corrente, "0.57", DIA, Channel.YIELD, "RENDIMENTO", null), null)).isFalse();
		}

		@Test
		void documentOfTheCounterparty() {
			Rule rule = rule(Rule.Conditions.builder().document("12.345.678/0001-90"));

			assertThat(rule.matches(fato(corrente, "-10.00", DIA, Channel.PIX, null, documento("Loja", "12345678000190")),
					null)).isTrue();
			assertThat(rule.matches(fato(corrente, "-10.00", DIA, Channel.PIX, null, documento("Loja", "999")), null))
				.isFalse();
			assertThat(rule.matches(fato(corrente, "-10.00", DIA, Channel.PIX, null, null), null)).isFalse();
		}

		private Rule rule(Rule.Conditions.Builder conditions) {
			return new Rule(1L, 1, true, conditions.build(), conta(esporte));
		}
	}

	@Test
	void withIdPriorityAndEnabledKeepTheRest() {
		Rule rule = Rule.exactly(BELTRANO, pix("-55.00", "Beltrano"), "Futebol", esporte.id(), false);

		Rule changed = rule.withId(7L).withPriority(3).withEnabled(false);

		assertThat(changed.id()).isEqualTo(7L);
		assertThat(changed.priority()).isEqualTo(3);
		assertThat(changed.enabled()).isFalse();
		assertThat(changed.when()).isEqualTo(rule.when());
		assertThat(changed.then()).isEqualTo(rule.then());
	}

	@Test
	void theStampGoesAlongAndDoesNotCountAsWhatTheRuleDecides() {
		Stamp stamp = new Stamp(Instant.parse("2026-10-01T12:00:00Z"), Instant.parse("2026-10-20T12:00:00Z"));
		Rule rule = Rule.exactly(BELTRANO, pix("-55.00", "Beltrano"), "Futebol", esporte.id(), false).withStamp(stamp);

		Rule moved = rule.withId(7L).withPriority(3);
		assertThat(moved.stamp()).isEqualTo(stamp);
		assertThat(moved.withConditions(rule.when()).withEnabled(true).stamp()).isEqualTo(stamp);
		assertThat(moved.decidesTheSameAs(rule.withStamp(null))).isTrue();
		assertThat(rule.decidesTheSameAs(rule.withEnabled(false))).isFalse();
		assertThat(rule.decidesTheSameAs(rule.withConditions(Rule.Conditions.builder().payee(4L).build()))).isFalse();
		assertThat(Rule.of(rule.when(), rule.then()).stamp()).isNull();
	}

	@Test
	void withConditionsKeepsTheRestAndSwapsTheCondition() {
		Rule rule = Rule.exactly(BELTRANO, pix("-55.00", "Beltrano"), "Futebol", esporte.id(), false)
			.withId(7L)
			.withPriority(3);
		Rule.Conditions other = Rule.Conditions.builder().payee(4L).build();

		Rule changed = rule.withConditions(other);

		assertThat(changed.when()).isEqualTo(other);
		assertThat(changed.id()).isEqualTo(7L);
		assertThat(changed.priority()).isEqualTo(3);
		assertThat(changed.then()).isEqualTo(rule.then());
	}
}
