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
import java.util.Set;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;

class RuleTest {

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account esporte = umaCategoria("Esporte");

	private static final Long BELTRANO = 3L;

	/** O "lembrar quando for R$ 55": o Beltrano, saindo, valor exato. */
	private Rule futebol() {
		BigDecimal valor = new BigDecimal("55.00");
		return Rule.of(Rule.Conditions.builder().payee(BELTRANO).direction(Direction.OUT).amount(valor, valor).build(),
				new Rule.Actions("Futebol", esporte.id(), false));
	}

	private Entry pix(String valor, String nome) {
		return fato(corrente, valor, DIA, Channel.PIX, "PIX ENVIADO", nome(nome));
	}

	private static Rule.Actions conta(Account account) {
		return new Rule.Actions(null, account.id(), false);
	}

	@Nested
	class Conditions {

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
			Rule futebol = futebol();

			assertThat(futebol.matches(pix("-55.00", "Beltrano"), BELTRANO)).isTrue();
			assertThat(futebol.matches(pix("-120.00", "Beltrano"), BELTRANO)).isFalse();
			// ele pagando de volta não é o futebol
			assertThat(futebol.matches(pix("55.00", "Beltrano"), BELTRANO)).isFalse();
			assertThat(futebol.matches(pix("-55.00", "Outro"), 4L)).isFalse();
			assertThat(futebol.matches(pix("-55.00", "Outro"), null)).isFalse();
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
	void onlyThePayeeSeparatesWhenThereIsNoDescriptionAmountNorDay() {
		assertThat(Rule.Conditions.builder().payee(BELTRANO).direction(Direction.OUT).channels(Set.of(Channel.PIX))
			.build()
			.onlyIdentifiesPayee()).isTrue();
		assertThat(Rule.Conditions.builder().payee(BELTRANO).amount(BigDecimal.TEN, BigDecimal.TEN).build()
			.onlyIdentifiesPayee()).isFalse();
		assertThat(Rule.Conditions.builder().payee(BELTRANO).days(1, 5).build().onlyIdentifiesPayee()).isFalse();
		assertThat(Rule.Conditions.builder().payee(BELTRANO).description(new TextMatch(Op.CONTAINS, "LUZ")).build()
			.onlyIdentifiesPayee()).isFalse();
	}

	@Test
	void withIdPriorityAndEnabledKeepTheRest() {
		Rule rule = futebol();

		Rule changed = rule.withId(7L).withPriority(3).withEnabled(false);

		assertThat(changed.id()).isEqualTo(7L);
		assertThat(changed.priority()).isEqualTo(3);
		assertThat(changed.enabled()).isFalse();
		assertThat(changed.when()).isEqualTo(rule.when());
		assertThat(changed.then()).isEqualTo(rule.then());
	}
}
