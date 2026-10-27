package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.classification.infra.payee.TrackedPayees;
import dev.financas.classification.infra.rule.TrackedRules;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;

/**
 * A fotografia de favorecido e regra ida e volta devolve um estado igual (como o
 * {@code SnapshotRoundTripTest} do Livro): um campo perdido seria um conflito falso no desfazer.
 */
class ClassificationSnapshotTest {

	private final TrackedPayees payees = new TrackedPayees(null, null, TestDatabase.JSON);

	private final TrackedRules rules = new TrackedRules(null, null, null, TestDatabase.JSON);

	@Test
	void aPayeeWithEverythingComesBackEqual() {
		Payee payee = new Payee(3L, Set.of(PayeeIdentifier.name("Beltrano Augusto"), PayeeIdentifier.document("123"),
				PayeeIdentifier.account(new CounterpartyAccount("260", "1", "99"))), "Beltrano");
		Payee minimal = new Payee(4L, Set.of(PayeeIdentifier.name("Primor")), null);

		assertThat(payees.fromSnapshot(payees.toSnapshot(payee))).isEqualTo(payee);
		assertThat(payees.fromSnapshot(payees.toSnapshot(minimal))).isEqualTo(minimal);
	}

	@Test
	void anOldSnapshotWithTheDefaultAccountAndSelfIsStillRead() {
		String old = """
				{"id":3,"nickname":"Beltrano","defaultAccountId":7,"self":true,
				 "identifiers":[{"kind":"NAME","value":"BELTRANO AUGUSTO"}],
				 "createdAt":null,"updatedAt":null}""";

		assertThat(payees.fromSnapshot(old))
			.isEqualTo(new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), "Beltrano"));
	}

	@Test
	void aRuleWithEverythingComesBackEqual() {
		Rule rule = new Rule(9L, 4, false, Rule.Conditions.builder()
			.payee(3L)
			.counterparty(new TextMatch(Op.STARTS_WITH, "AURORA"))
			.description(new TextMatch(Op.CONTAINS, "PIX"))
			.channels(Set.of(Channel.PIX, Channel.DEBIT))
			.direction(Direction.OUT)
			.amount(new BigDecimal("55"), new BigDecimal("55"))
			.days(1, 31)
			.account(2L)
			.document("123")
			.build(), new Rule.Actions("Futebol", 8L, true));
		Rule minimal = new Rule(10L, 1, true, Rule.Conditions.builder().direction(Direction.IN).build(),
				new Rule.Actions(null, null, true));

		assertThat(rules.fromSnapshot(rules.toSnapshot(rule))).isEqualTo(rule);
		assertThat(rules.fromSnapshot(rules.toSnapshot(minimal))).isEqualTo(minimal);
	}
}
