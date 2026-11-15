package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.infra.account.JdbcAccountRepository;

/** As perguntas que o port das regras responde no SQL, no lugar da lista inteira (#558, etapa 6). */
class RulesQuestionsPersistenceTest {

	@TempDir
	Path dir;

	private JdbcRuleRepository rules;

	private long ana;

	private long bia;

	private Account market;

	@BeforeEach
	void setUp() {
		var jdbc = TestDatabase.copyIn(dir);
		rules = new JdbcRuleRepository(jdbc);
		var payees = new JdbcPayeeRepository(jdbc);
		market = new JdbcAccountRepository(jdbc, TestDatabase.JSON)
			.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		ana = payees.save(Payee.createFor(PayeeIdentifier.name("ANA"))).id();
		bia = payees.save(Payee.createFor(PayeeIdentifier.name("BIA"))).id();
	}

	private Rule save(Rule rule, int priority) {
		return rules.save(rule.withPriority(priority));
	}

	@Test
	void anEmptyTableHasNoExtremesAndNoRules() {
		assertThat(rules.count()).isZero();
		assertThat(rules.maxPriority()).isEmpty();
		assertThat(rules.minPriority()).isEmpty();
		assertThat(rules.existsWithPayee(ana)).isFalse();
	}

	@Test
	void theQuestionsAreAnsweredByTheKeyAndByThePriority() {
		Rule first = save(PayeeRules.rule(ana, null, market.id()), 3);
		Rule second = save(PayeeRules.rule(ana, Direction.IN, market.id()), 7);
		Rule other = save(PayeeRules.rule(bia, null, market.id()), 5);

		assertThat(rules.count()).isEqualTo(3);
		assertThat(rules.minPriority()).hasValue(3);
		assertThat(rules.maxPriority()).hasValue(7);
		assertThat(rules.existsWithPayee(ana)).isTrue();
		assertThat(rules.existsWithPayee(bia + 100)).isFalse();
		assertThat(rules.findByPayee(ana)).containsExactly(first, second);
		assertThat(rules.findByPriorityBetween(4, 7)).containsExactly(other, second);
		assertThat(rules.findByIds(List.of(second.id(), first.id(), 999L))).containsExactly(first, second);
	}
}
