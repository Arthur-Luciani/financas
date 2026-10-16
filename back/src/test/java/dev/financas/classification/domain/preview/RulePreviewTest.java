package dev.financas.classification.domain.preview;

import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.preview.RulePreview.Change;
import dev.financas.classification.domain.preview.RulePreview.RuleCount;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class RulePreviewTest {

	private final Plano plano = new Plano();

	private final Payee beltrano = new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO")), "Beltrano", null, false);

	/** Tudo para Beltrano é Pessoas. */
	private final Rule pessoas = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
			new Rule.Actions(null, plano.pessoas.id(), false));

	private Classifier now(List<Rule> rules) {
		return Classifier.of(new Payees(List.of(beltrano)), rules, plano.contas());
	}

	private static Rule draft(Rule.Conditions when, Rule.Actions then, int priority) {
		return new Rule(RulePreview.DRAFT_ID, priority, true, when, then);
	}

	private final Rule.Conditions futebol = Rule.Conditions.builder()
		.payee(3L)
		.direction(Direction.OUT)
		.amount(new java.math.BigDecimal("55"), new java.math.BigDecimal("55"))
		.build();

	@Test
	void aNewRuleOnTopTakesTransactionsFromTheRuleBelow() {
		Classifier now = now(List.of(pessoas));
		Transaction jogo = now.apply(pix(plano.corrente, "-55.00", "Beltrano"));
		Transaction churrasco = now.apply(pix(plano.corrente, "-120.00", "Beltrano"));
		Rule draft = draft(futebol, new Rule.Actions("Futebol", plano.esporte.id(), false), 0);

		RulePreview.Result preview = RulePreview.of(List.of(jogo, churrasco), now, now.withRules(List.of(draft, pessoas)),
				draft, null, UnaryOperator.identity());

		assertThat(preview.changes()).singleElement().satisfies(change -> {
			assertThat(change.transaction()).isEqualTo(jogo);
			assertThat(change.nameBefore()).isEqualTo("Beltrano");
			assertThat(change.nameAfter()).isEqualTo("Futebol");
			assertThat(change.accountBefore()).isEqualTo(plano.pessoas.id());
			assertThat(change.accountAfter()).isEqualTo(plano.esporte.id());
			assertThat(change.pendingAfter()).isFalse();
		});
		assertThat(preview.takenFrom()).containsExactly(new RuleCount(1L, 1));
		assertThat(preview.shadowedBy()).isEmpty();
		assertThat(preview.matchCount()).isEqualTo(1);
	}

	@Test
	void aRuleAboveThatKeepsTheTransactionsShadowsTheDraft() {
		Classifier now = now(List.of(pessoas));
		Transaction jogo = now.apply(pix(plano.corrente, "-55.00", "Beltrano"));
		Rule draft = draft(futebol, new Rule.Actions(null, plano.esporte.id(), false), 2);

		RulePreview.Result preview = RulePreview.of(List.of(jogo), now, now.withRules(List.of(pessoas, draft)), draft,
				null, UnaryOperator.identity());

		assertThat(preview.changes()).isEmpty();
		assertThat(preview.shadowedBy()).containsExactly(new RuleCount(1L, 1));
		assertThat(preview.matchCount()).isEqualTo(1);
	}

	@Test
	void manualTransactionsThatMatchAreListedButDoNotChange() {
		Classifier now = now(List.of());
		Transaction manual = pix(plano.corrente, "-55.00", "Beltrano").classify(plano.hobbies, ClassificationSource.MANUAL);
		Rule draft = draft(futebol, new Rule.Actions(null, plano.esporte.id(), false), 0);

		RulePreview.Result preview = RulePreview.of(List.of(manual), now, now.withRules(List.of(draft)), draft, null,
				UnaryOperator.identity());

		assertThat(preview.changes()).isEmpty();
		assertThat(preview.manual()).containsExactly(manual);
	}

	@Test
	void theOriginIsForcedToFollowTheDraft() {
		Classifier now = now(List.of());
		Transaction origin = pix(plano.corrente, "-55.00", "Beltrano").withTitle("Pelada")
			.classify(plano.hobbies, ClassificationSource.MANUAL);
		Rule draft = draft(futebol, new Rule.Actions("Futebol", plano.esporte.id(), false), 0);

		RulePreview.Result preview = RulePreview.of(List.of(origin), now, now.withRules(List.of(draft)), draft,
				origin.id(), tx -> tx.withTitle(null).release(plano.aClassificar));

		assertThat(preview.changes()).extracting(Change::nameAfter, Change::accountAfter)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("Futebol", plano.esporte.id()));
		assertThat(preview.manual()).isEmpty();
	}

	@Test
	void deletingARuleSendsItsTransactionsBackToPending() {
		Classifier now = now(List.of(pessoas));
		Transaction jogo = now.apply(pix(plano.corrente, "-55.00", "Beltrano"));
		Transaction outro = now.apply(pix(plano.corrente, "-10.00", "Loja"));

		RulePreview.Result preview = RulePreview.of(List.of(jogo, outro), now, now.withRules(List.of()), null, null,
				UnaryOperator.identity());

		assertThat(preview.changes()).singleElement().satisfies(change -> {
			assertThat(change.pendingAfter()).isTrue();
			assertThat(change.accountAfter()).isNull();
		});
		assertThat(preview.takenFrom()).containsExactly(new RuleCount(1L, 1));
		assertThat(preview.matchCount()).isZero();
	}

	@Test
	void changesAreListedFromTheMostRecent() {
		Classifier now = now(List.of());
		List<Transaction> all = new ArrayList<>();
		all.add(pix(plano.corrente, "-1.00", "Aurora", plano.corrente.openedOn().plusDays(1)));
		all.add(pix(plano.corrente, "-2.00", "Aurora", plano.corrente.openedOn().plusDays(9)));
		Rule draft = draft(Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "AURORA")).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false), 0);

		RulePreview.Result preview = RulePreview.of(all, now, now.withRules(List.of(draft)), draft, null,
				UnaryOperator.identity());

		assertThat(preview.changes()).extracting(Change::transaction).containsExactly(all.get(1), all.get(0));
		assertThat(preview.draftId()).isEqualTo(RulePreview.DRAFT_ID);
	}
}
