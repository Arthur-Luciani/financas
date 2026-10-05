package dev.financas.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.rule.Rule.Direction;
import dev.financas.domain.transaction.NameSource;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

class ClassifierTest {

	private static final Instant NOW = Instant.parse("2026-09-29T12:00:00Z");
	private static final long NOT_SPENDING = 11;
	private static final long RESTAURANTES = 2;
	private static final long TRANSPORTE = 5;
	private static final long HOBBIES = 6;
	private static final long PESSOAS = 9;

	private static final Payee BELTRANO = Payee.reconstruct(3L, "Beltrano", PESSOAS, false, List.of("BELTRANO"), NOW,
			NOW);

	@Test
	void footballIsExactlyFiftyFiveAndBarbecueFallsBackToTheDefault() {
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)),
				List.of(rule(1, Rule.exactly(3L, pix("Beltrano", "-55.00"), "Futebol", HOBBIES, false))));

		assertThat(c.nameOf(pix("Beltrano", "-55.00")).name()).isEqualTo("Futebol");
		assertThat(c.nameOf(pix("Beltrano", "-55.00")).source()).isEqualTo(NameSource.RULE);
		assertThat(c.categoryFor(pix("Beltrano", "-55.00"), NOT_SPENDING, Set.of())).isEqualTo(HOBBIES);

		// churrasco: nao casa, fica com o padrao
		assertThat(c.nameOf(pix("Beltrano", "-120.00")).name()).isEqualTo("Beltrano");
		assertThat(c.categoryFor(pix("Beltrano", "-120.00"), NOT_SPENDING, Set.of())).isEqualTo(PESSOAS);
		// 55 recebido (ele pagando de volta) nao e o futebol
		assertThat(c.nameOf(pix("Beltrano", "55.00")).name()).isEqualTo("Beltrano");
	}

	@Test
	void eachFieldComesFromTheFirstRuleThatDefinesIt() {
		Rule nameOnly = rule(1, Rule.of(3L, Direction.OUT, new BigDecimal("50"), new BigDecimal("60"), null,
				"Futebol", null, false));
		Rule categoryOnly = rule(2, Rule.of(3L, Direction.OUT, null, null, null, null, HOBBIES, false));
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)), List.of(categoryOnly, nameOnly));

		Transaction futebol = pix("Beltrano", "-55.00");
		assertThat(c.nameOf(futebol).name()).isEqualTo("Futebol");
		// a primeira nao da categoria: vem a da segunda regra, nao a padrao
		assertThat(c.categoryFor(futebol, NOT_SPENDING, Set.of())).isEqualTo(HOBBIES);
		assertThat(c.followedRule(futebol)).contains(categoryOnly);
		assertThat(c.nameRule(futebol)).contains(nameOnly);
	}

	@Test
	void resolutionHasTheNameThePayeeAndTheRuleOfEachField() {
		Rule nameOnly = rule(1, Rule.of(3L, Direction.OUT, new BigDecimal("50"), new BigDecimal("60"), null,
				"Futebol", null, false));
		Rule categoryOnly = rule(2, Rule.of(3L, Direction.OUT, null, null, null, null, HOBBIES, true));
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)), List.of(categoryOnly, nameOnly));

		assertThat(c.resolve(pix("Beltrano", "-55.00")))
			.isEqualTo(new Resolution(3L, "Beltrano", "Futebol", NameSource.RULE, 1L, 2L, 2L));
		assertThat(c.resolve(pix("Beltrano", "-55.00")).followedRuleId()).isEqualTo(2L);
		assertThat(c.resolve(pix("Beltrano", "-55.00").withTitle("Churrasco")))
			.isEqualTo(new Resolution(3L, "Beltrano", "Churrasco", NameSource.MANUAL, 1L, 2L, 2L));
		assertThat(c.resolve(pix("Outra Pessoa", "-55.00")))
			.isEqualTo(new Resolution(null, "Outra Pessoa", "Outra Pessoa", NameSource.ORIGINAL, null, null, null));
	}

	@Test
	void containsCatchesVariantsOfTheSameStoreAcrossPayees() {
		Rule aurora = rule(1, Rule.of(null, Direction.OUT, null, null, null, null, RESTAURANTES, false)
			.withCounterparty(new TextMatch(TextMatch.Op.CONTAINS, "Aurora")));
		Classifier c = Classifier.of(PayeeBook.empty(), List.of(aurora));

		assertThat(c.categoryFor(debit("AuroraVilanova", "-36.00"), NOT_SPENDING, Set.of())).isEqualTo(RESTAURANTES);
		assertThat(c.categoryFor(debit("AURORA", "-12.00"), NOT_SPENDING, Set.of())).isEqualTo(RESTAURANTES);
		assertThat(c.categoryFor(debit("Primor", "-12.00"), NOT_SPENDING, Set.of())).isNull();
	}

	@Test
	void extraordinaryComesFromAnyMatchingRule() {
		Rule bigMarketplace = rule(1, Rule.of(null, Direction.OUT, new BigDecimal("500"), null, null, null, null, true)
			.withCounterparty(new TextMatch(TextMatch.Op.IS, "PIX Marketplace")));
		Classifier c = Classifier.of(PayeeBook.empty(), List.of(bigMarketplace));

		assertThat(c.extraordinary(pix("Pix Marketplace", "-645.05"))).isTrue();
		assertThat(c.extraordinary(pix("Pix Marketplace", "-31.82"))).isFalse();
		// so marca: nao da categoria
		assertThat(c.categoryFor(pix("Pix Marketplace", "-645.05"), NOT_SPENDING, Set.of())).isNull();
	}

	@Test
	void archivedCategoryIsSkippedAndTheNextRuleApplies() {
		Rule first = rule(1, Rule.of(3L, Direction.OUT, null, null, null, null, HOBBIES, false));
		Rule second = rule(2, Rule.of(3L, Direction.OUT, null, null, null, null, TRANSPORTE, false));
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)), List.of(second, first));

		assertThat(c.categoryFor(pix("Beltrano", "-10.00"), NOT_SPENDING, Set.of(HOBBIES))).isEqualTo(TRANSPORTE);
		// as duas arquivadas: vale a categoria padrao do favorecido
		assertThat(c.categoryFor(pix("Beltrano", "-10.00"), NOT_SPENDING, Set.of(HOBBIES, TRANSPORTE))).isEqualTo(PESSOAS);
	}

	@Test
	void disabledRuleMatchesNothing() {
		Rule off = rule(1, Rule.of(3L, Direction.OUT, null, null, null, "Futebol", HOBBIES, false)).withEnabled(false);
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)), List.of(off));
		assertThat(c.nameOf(pix("Beltrano", "-55.00")).name()).isEqualTo("Beltrano");
		assertThat(c.categoryFor(pix("Beltrano", "-55.00"), NOT_SPENDING, Set.of())).isEqualTo(PESSOAS);
	}

	@Test
	void salaryRangeDescriptionKindAndDay() {
		Rule range = Rule.of(null, Direction.IN, new BigDecimal("3500"), new BigDecimal("4500"), null, "Salário", null,
				false);
		Rule byDescription = Rule.of(null, null, null, null, new TextMatch(TextMatch.Op.IS, "ted conta salario"),
				"Salário", null, false);
		Rule startsOfMonth = byDescription.withDays(1, 10).withKinds(Set.of(TransactionKind.TRANSFER_RECEIVED));

		assertThat(range.matches(ted("3500.00", 6), null)).isTrue();
		assertThat(range.matches(ted("1800.00", 6), null)).isFalse();
		assertThat(byDescription.matches(ted("1800.00", 6), null)).isTrue();
		assertThat(startsOfMonth.matches(ted("1800.00", 6), null)).isTrue();
		assertThat(startsOfMonth.matches(ted("1800.00", 20), null)).isFalse();
	}

	@Test
	void selfSendsOutflowsToNotSpendingAndKeepsDefaultForTheRest() {
		Payee me = Payee.reconstruct(1L, null, 3L, true, List.of("FULANO DE TAL"), NOW, NOW);
		Classifier c = Classifier.of(PayeeBook.of(List.of(me)), List.of());
		assertThat(c.categoryFor(pix("Fulano de Tal", "-100.00"), NOT_SPENDING, Set.of())).isEqualTo(NOT_SPENDING);
		assertThat(c.categoryFor(pix("Fulano de Tal", "100.00"), NOT_SPENDING, Set.of())).isEqualTo(3L);
	}

	@Test
	void nameComesFromTitleThenNicknameThenStatement() {
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)), List.of());
		assertThat(c.nameOf(pix("Beltrano", "-55.00")).name()).isEqualTo("Beltrano");
		assertThat(c.nameOf(pix("Beltrano", "-55.00")).source()).isEqualTo(NameSource.NICKNAME);
		assertThat(c.nameOf(pix("Beltrano", "-55.00").withTitle("Churrasco")).name()).isEqualTo("Churrasco");
		assertThat(c.nameOf(pix("Beltrano", "-55.00").withTitle("Churrasco")).payeeName()).isEqualTo("Beltrano");
		assertThat(Classifier.empty().nameOf(pix("Fulano de Tal", "-55.00")).name()).isEqualTo("Fulano de Tal");
	}

	@Test
	void groupKeyFollowsTheNamingRule() {
		Classifier c = Classifier.of(PayeeBook.of(List.of(BELTRANO)),
				List.of(rule(7, Rule.exactly(3L, pix("Beltrano", "-55.00"), "Futebol", null, false))));
		assertThat(c.groupKeyOf(pix("Beltrano", "-55.00"))).isEqualTo("rule:7");
		assertThat(c.groupKeyOf(pix("Beltrano", "-120.00"))).isEqualTo("payee:3");
		assertThat(c.groupKeyOf(pix("Outra Pessoa", "-120.00"))).isEqualTo("key:OUTRA PESSOA");
	}

	@Test
	void ruleThatOnlyIdentifiesAGenericPayeeIsCaught() {
		Payee marketplace = Payee.reconstruct(4L, null, null, false, List.of("PIX MARKETPLACE"), NOW, NOW);
		Classifier c = Classifier.of(PayeeBook.of(List.of(marketplace)), List.of());
		assertThat(c.onlyIdentifiesGeneric(Rule.of(4L, Direction.OUT, null, null, null, null, 7L, false))).isTrue();
		assertThat(c.onlyIdentifiesGeneric(
				Rule.of(4L, Direction.OUT, new BigDecimal("29.90"), new BigDecimal("29.90"), null, null, 7L, false)))
			.isFalse();
		assertThat(c.onlyIdentifiesGeneric(Rule.of(null, Direction.OUT, null, null, null, null, 7L, false)
			.withCounterparty(new TextMatch(TextMatch.Op.IS, "Pix Marketplace")))).isTrue();
	}

	@Test
	void ruleNeedsAConditionAndAResultAndSaneValues() {
		assertThatThrownBy(() -> Rule.of(null, null, null, null, null, "Futebol", null, false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Rule.of(3L, Direction.OUT, null, null, null, null, null, false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Rule.of(3L, null, new BigDecimal("60"), new BigDecimal("50"), null, "x", null, false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new TextMatch(TextMatch.Op.CONTAINS, "ab")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Rule.of(3L, null, null, null, null, "x", null, false).withDays(20, 10))
			.isInstanceOf(IllegalArgumentException.class);
		// so extraordinario ja e um resultado
		assertThat(Rule.of(3L, null, null, null, null, null, null, true).extraordinary()).isTrue();
	}

	@Test
	void sameAmountWithDifferentScaleIsTheSameRule() {
		Rule a = Rule.of(3L, Direction.OUT, new BigDecimal("55"), new BigDecimal("55"), null, "Futebol", null, false);
		Rule b = Rule.of(3L, Direction.OUT, new BigDecimal("55.00"), new BigDecimal("55.0"), null, "Futebol", null,
				false);
		assertThat(a).isEqualTo(b);
		assertThat(a.withPriority(4).sameAs(b)).isTrue();
	}

	private static Rule rule(long id, Rule rule) {
		return rule.withId(id).withPriority((int) id);
	}

	private static Transaction pix(String counterparty, String amount) {
		BigDecimal value = new BigDecimal(amount);
		boolean out = value.signum() < 0;
		return Transaction.reconstruct(1L, 1, 0, LocalDate.of(2026, 8, 5), null,
				out ? TransactionKind.PIX_SENT : TransactionKind.PIX_RECEIVED, out ? "PIX ENVIADO" : "PIX RECEBIDO",
				counterparty, null, value, null, null, false, null, null, null, NOW);
	}

	private static Transaction debit(String counterparty, String amount) {
		return Transaction.reconstruct(3L, 1, 2, LocalDate.of(2026, 8, 7), null, TransactionKind.DEBIT_CARD,
				"DEBITO VISA ELECTRON BRASIL", counterparty, null, new BigDecimal(amount), null, null, false, null, null,
				null, NOW);
	}

	private static Transaction ted(String amount, int day) {
		return Transaction.reconstruct(2L, 1, 1, LocalDate.of(2026, 8, day), null, TransactionKind.TRANSFER_RECEIVED,
				"TED CONTA SALARIO", "FULANO", null, new BigDecimal(amount), null, null, false, null, null, null, NOW);
	}
}
