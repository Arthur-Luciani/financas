package dev.financas.insights.domain.cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.insights.domain.cycle.Learned.Kind;

/**
 * O que o Cofre aprendeu na semana (ADR-0027, item 1, capítulo 4), lido dos lotes de decisão: as regras
 * criadas ou editadas, os favorecidos que ganharam categoria padrão e os nomes juntados.
 */
class LearningTest {

	private static final Instant NOW = Instant.parse("2026-10-10T15:00:00Z");

	private static final long FUTEBOL = 41;

	private static final long MERCADO = 42;

	private final AtomicLong batchIds = new AtomicLong();

	private final List<ChangeBatch> batches = new ArrayList<>();

	private final List<Rule> rules = new ArrayList<>();

	private final List<Payee> payees = new ArrayList<>();

	private static Rule rule(long id, String description, long account) {
		return new Rule(id, 1, true,
				Rule.Conditions.builder().description(new TextMatch(TextMatch.Op.CONTAINS, description)).build(),
				new Rule.Actions(null, account, false));
	}

	private static Payee payee(long id, String name, Long account) {
		return new Payee(id, Set.of(PayeeIdentifier.name(name)), null, account, false);
	}

	private void batch(Instant at, ChangeCause cause, AggregateChange... changes) {
		batches.add(new ChangeBatch(batchIds.incrementAndGet(), at, cause, "lote", null, null, List.of(changes)));
	}

	private static AggregateChange ruleChange(Rule before, Rule after) {
		return new AggregateChange(new AggregateKey("rule", (before == null ? after : before).id()), before, after);
	}

	private static AggregateChange payeeChange(Payee before, Payee after) {
		return new AggregateChange(new AggregateKey("payee", (before == null ? after : before).id()), before, after);
	}

	private static Instant ago(long hours) {
		return NOW.minus(Duration.ofHours(hours));
	}

	private List<Learned> learned() {
		return Learning.of(batches, NOW, rules, payees);
	}

	@Test
	void aNewRuleIsLearned() {
		Rule futebol = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(futebol);
		batch(ago(2), ChangeCause.RULES, ruleChange(null, futebol));

		assertThat(learned()).extracting(Learned::kind, Learned::id, Learned::at)
			.containsExactly(tuple(Kind.RULE_NEW, 1L, ago(2)));
	}

	@Test
	void anEditedRuleIsLearnedOnceWithTheLastTime() {
		Rule before = rule(1, "FUTEBOL", MERCADO);
		Rule after = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(after);
		batch(ago(5), ChangeCause.RULES, ruleChange(before, rule(1, "BOLA", MERCADO)));
		batch(ago(3), ChangeCause.REVIEW, ruleChange(rule(1, "BOLA", MERCADO), after));

		assertThat(learned()).extracting(Learned::kind, Learned::id, Learned::at)
			.containsExactly(tuple(Kind.RULE_EDITED, 1L, ago(3)));
	}

	@Test
	void aRuleCreatedAndEditedInTheWeekIsNew() {
		Rule futebol = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(futebol);
		batch(ago(5), ChangeCause.RULES, ruleChange(null, rule(1, "FUTEBOL", MERCADO)));
		batch(ago(3), ChangeCause.RULES, ruleChange(rule(1, "FUTEBOL", MERCADO), futebol));

		assertThat(learned()).extracting(Learned::kind, Learned::at).containsExactly(tuple(Kind.RULE_NEW, ago(3)));
	}

	@Test
	void movingARuleInTheListIsNotLearning() {
		Rule futebol = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(futebol.withPriority(5));
		batch(ago(2), ChangeCause.RULES, ruleChange(futebol, futebol.withPriority(5)));

		assertThat(learned()).isEmpty();
	}

	@Test
	void aRuleThatNoLongerExistsOrIsOffIsNotLearned() {
		Rule apagada = rule(1, "FUTEBOL", FUTEBOL);
		Rule desligada = rule(2, "BOLA", FUTEBOL);
		rules.add(desligada.withEnabled(false));
		batch(ago(2), ChangeCause.RULES, ruleChange(null, apagada), ruleChange(null, desligada));

		assertThat(learned()).isEmpty();
	}

	@Test
	void aPayeeThatGainedADefaultCategoryIsLearned() {
		Payee before = payee(7, "MERCADO BOM PRECO", null);
		Payee after = payee(7, "MERCADO BOM PRECO", MERCADO);
		payees.add(after);
		batch(ago(1), ChangeCause.PAYEES, payeeChange(before, after));

		assertThat(learned()).extracting(Learned::kind, Learned::id)
			.containsExactly(tuple(Kind.DEFAULT_CATEGORY, 7L));
	}

	@Test
	void aNewPayeeWithADefaultCategoryIsLearned() {
		Payee created = payee(7, "MERCADO BOM PRECO", MERCADO);
		payees.add(created);
		batch(ago(1), ChangeCause.REVIEW, payeeChange(null, created));

		assertThat(learned()).extracting(Learned::kind).containsExactly(Kind.DEFAULT_CATEGORY);
	}

	@Test
	void aNicknameAloneOrALostDefaultIsNotLearned() {
		Payee before = payee(7, "MERCADO BOM PRECO", MERCADO);
		Payee renamed = before.withNickname("Mercado");
		Payee lost = payee(8, "PADARIA", MERCADO);
		payees.add(renamed);
		payees.add(payee(8, "PADARIA", null));
		batch(ago(2), ChangeCause.PAYEES, payeeChange(before, renamed));
		batch(ago(1), ChangeCause.PAYEES, payeeChange(payee(8, "PADARIA", null), lost));

		assertThat(learned()).isEmpty();
	}

	@Test
	void joiningTwoPayeesIsLearnedWithTheOtherName() {
		Payee kept = payee(7, "POSTO CENTRAL", null);
		Payee other = payee(8, "POSTO CENTRAL 2", null);
		Payee merged = kept.merge(other);
		payees.add(merged);
		batch(ago(1), ChangeCause.PAYEES, payeeChange(kept, merged), payeeChange(other, null));

		assertThat(learned()).extracting(Learned::kind, Learned::id, Learned::joinedName)
			.containsExactly(tuple(Kind.JOINED, 7L, "POSTO CENTRAL 2"));
	}

	@Test
	void undoneBatchesUndoAndMigrationAndTheSourceDoNotCount() {
		Rule futebol = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(futebol);
		batches.add(new ChangeBatch(90, ago(3), ChangeCause.RULES, "lote", null, 91L, List.of(ruleChange(null, futebol))));
		batch(ago(2), ChangeCause.UNDO, ruleChange(null, futebol));
		batch(ago(2), ChangeCause.MIGRATION, ruleChange(null, futebol));
		batch(ago(2), ChangeCause.SYNC, ruleChange(null, futebol));

		assertThat(learned()).isEmpty();
	}

	@Test
	void onlyTheLastSevenDaysCount() {
		Rule velha = rule(1, "FUTEBOL", FUTEBOL);
		Rule nova = rule(2, "BOLA", FUTEBOL);
		rules.add(velha);
		rules.add(nova);
		batch(NOW.minus(Duration.ofDays(8)), ChangeCause.RULES, ruleChange(null, velha));
		batch(NOW.minus(Duration.ofDays(7)).plusSeconds(1), ChangeCause.RULES, ruleChange(null, nova));

		assertThat(learned()).extracting(Learned::id).containsExactly(2L);
	}

	@Test
	void theNewestComeFirst() {
		for (long id = 1; id <= 5; id++) {
			Rule r = rule(id, "REGRA " + id, FUTEBOL);
			rules.add(r);
			batch(ago(10 - id), ChangeCause.RULES, ruleChange(null, r));
		}

		assertThat(learned()).extracting(Learned::id).containsExactly(5L, 4L, 3L, 2L, 1L);
	}

	@Test
	void amountsDoNotMatterHere() {
		Rule before = rule(1, "FUTEBOL", FUTEBOL);
		Rule after = new Rule(1L, 1, true,
				Rule.Conditions.builder()
					.description(new TextMatch(TextMatch.Op.CONTAINS, "FUTEBOL"))
					.amount(new BigDecimal("55.00"), new BigDecimal("55.00"))
					.build(),
				before.then());
		rules.add(after);
		batch(ago(1), ChangeCause.RULES, ruleChange(before, after));

		assertThat(learned()).extracting(Learned::kind).containsExactly(Kind.RULE_EDITED);
	}

	@Test
	void theRulesRepointedByAJoinAreNotEdits() {
		Payee kept = payee(7, "POSTO CENTRAL", null);
		Payee other = payee(8, "POSTO CENTRAL 2", null);
		payees.add(kept.merge(other));
		Rule before = new Rule(3L, 1, true, Rule.Conditions.builder().payee(8L).build(), new Rule.Actions(null, MERCADO, false));
		Rule after = before.withConditions(before.when().withPayee(7L));
		rules.add(after);
		batch(ago(1), ChangeCause.PAYEES, payeeChange(kept, kept.merge(other)), payeeChange(other, null),
				ruleChange(before, after));

		assertThat(learned()).extracting(Learned::kind).containsExactly(Kind.JOINED);
	}

	@Test
	void aRedoCountsAgain() {
		Rule futebol = rule(1, "FUTEBOL", FUTEBOL);
		rules.add(futebol);
		batches.add(new ChangeBatch(10, ago(3), ChangeCause.RULES, "Regra", null, 11L, List.of(ruleChange(null, futebol))));
		batches.add(new ChangeBatch(11, ago(2), ChangeCause.UNDO, "Desfazer: Regra", 10L, 12L, List.of(ruleChange(futebol, null))));
		batches.add(new ChangeBatch(12, ago(1), ChangeCause.UNDO, "Refazer: Regra", 11L, null, List.of(ruleChange(null, futebol))));

		assertThat(learned()).extracting(Learned::kind, Learned::at).containsExactly(tuple(Kind.RULE_NEW, ago(1)));
	}

	@Test
	void anUndoThatBringsBackAnOldDefaultIsNotLearning() {
		Payee before = payee(7, "MERCADO BOM PRECO", MERCADO);
		Payee after = payee(7, "MERCADO BOM PRECO", FUTEBOL);
		payees.add(before);
		batches.add(new ChangeBatch(10, ago(3), ChangeCause.PAYEES, "Favorecido", null, 11L, List.of(payeeChange(before, after))));
		batches.add(new ChangeBatch(11, ago(2), ChangeCause.UNDO, "Desfazer: Favorecido", 10L, null, List.of(payeeChange(after, before))));

		assertThat(learned()).isEmpty();
	}

	@Test
	void aNewRuleOnlyMovedLaterKeepsItsTime() {
		Rule a = rule(1, "FUTEBOL", FUTEBOL);
		Rule b = rule(2, "BOLA", FUTEBOL);
		rules.add(a.withPriority(0));
		rules.add(b);
		batch(ago(5), ChangeCause.RULES, ruleChange(null, a));
		batch(ago(3), ChangeCause.RULES, ruleChange(null, b));
		batch(ago(1), ChangeCause.RULES, ruleChange(a, a.withPriority(0)));

		assertThat(learned()).extracting(Learned::id, Learned::at).containsExactly(tuple(2L, ago(3)), tuple(1L, ago(5)));
	}
}
