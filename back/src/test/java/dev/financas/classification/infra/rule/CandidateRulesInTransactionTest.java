package dev.financas.classification.infra.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.domain.classifier.Candidates.Subject;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.history.infra.SpringTransactionReads;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.infra.account.JdbcAccountRepository;

/**
 * As regras candidatas pela peça da transação do banco (ADR-0053, #565 etapa 6): na mesma transação, o favorecido e o
 * sujeito já lidos não voltam ao banco, só os novos; a gravação de uma regra esquece as candidatas, e o resultado é
 * sempre o mesmo da leitura sem a peça.
 */
class CandidateRulesInTransactionTest {

	@TempDir
	Path dir;

	private TransactionTemplate inTransaction;

	private JdbcRuleRepository rules;

	private JdbcCandidateRuleRepository candidates;

	private JdbcCandidateRuleRepository withoutReads;

	private Account checking;

	private Account market;

	private long beltrano;

	@BeforeEach
	void setUp() {
		DataSource dataSource = TestDatabase.observedDataSourceIn(dir);
		JdbcClient jdbc = JdbcClient.create(dataSource);
		inTransaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		SpringTransactionReads reads = new SpringTransactionReads();
		rules = new JdbcRuleRepository(jdbc, reads);
		candidates = new JdbcCandidateRuleRepository(jdbc, reads);
		withoutReads = new JdbcCandidateRuleRepository(jdbc);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		beltrano = new JdbcPayeeRepository(jdbc).save(Payee.createFor(PayeeIdentifier.name("BELTRANO AUGUSTO"))).id();
		rules.save(rule(1, Rule.Conditions.builder().payee(beltrano).build()));
		rules.save(rule(2, Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "beltrano")).build()));
		rules.save(rule(3, Rule.Conditions.builder().direction(Direction.IN).build()));
	}

	private Rule rule(int priority, Rule.Conditions when) {
		return new Rule(null, priority, true, when, new Rule.Actions(null, market.id(), false));
	}

	private Subject out(String counterparty) {
		return new Subject(checking.id(), null, Direction.OUT, new BigDecimal("55.00"), 5, counterparty, "PIX ENVIADO");
	}

	private Subject in(String counterparty) {
		return new Subject(checking.id(), null, Direction.IN, new BigDecimal("10.00"), 7, counterparty, "PIX RECEBIDO");
	}

	@Test
	void whatTheTransactionAlreadyReadIsNotReadAgainAndOnlyTheNewSubjectsGoToTheDatabase() {
		List<WorkUnit.Execution> second = inTransaction.execute(status -> {
			assertThat(candidates.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano)))
				.isEqualTo(withoutReads.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano)));
			WorkUnit unit = WorkUnit.open("de novo");
			try {
				assertThat(candidates.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano)))
					.extracting(Rule::priority)
					.containsExactly(1, 2);
				assertThat(candidates.findCandidates(List.of(out("BELTRANO AUGUSTO"), in("FULANO")), Set.of()))
					.extracting(Rule::priority)
					.containsExactly(2, 3);
			}
			finally {
				unit.close();
			}
			return unit.executions();
		});

		// só o sujeito novo foi ao banco, e o favorecido não
		assertThat(second).singleElement()
			.satisfies(execution -> assertThat(execution.parameters()).contains("FULANO"));
	}

	@Test
	void aSavedOrDeletedRuleForgetsTheCandidates() {
		inTransaction.executeWithoutResult(status -> {
			candidates.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano));

			Rule saved = rules.save(rule(4, Rule.Conditions.builder().direction(Direction.OUT).build()));
			assertThat(candidates.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano)))
				.extracting(Rule::priority)
				.containsExactly(1, 2, 4);

			rules.delete(saved.id());
			assertThat(candidates.findCandidates(List.of(out("BELTRANO AUGUSTO")), Set.of(beltrano)))
				.extracting(Rule::priority)
				.containsExactly(1, 2);
		});
	}

}
