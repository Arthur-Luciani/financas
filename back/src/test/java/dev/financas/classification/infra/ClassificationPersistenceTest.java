package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.application.suggestion.DismissalRepository.Kind;
import dev.financas.classification.domain.classifier.NameSource;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.resolution.JdbcResolutionRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.classification.infra.suggestion.JdbcDismissalRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/** Ida e volta de favorecido, regra, resolução e dispensas no SQLite (com as restrições do banco). */
class ClassificationPersistenceTest {

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcPayeeRepository payees;

	private JdbcRuleRepository rules;

	private JdbcResolutionRepository resolutions;

	private JdbcDismissalRepository dismissals;

	private JdbcAccountRepository accounts;

	private Account checking;

	private Account market;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		payees = new JdbcPayeeRepository(jdbc);
		rules = new JdbcRuleRepository(jdbc);
		resolutions = new JdbcResolutionRepository(jdbc);
		dismissals = new JdbcDismissalRepository(jdbc);
		accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
	}

	@Test
	void aPayeeGoesAndComesBackWithItsIdentifiers() {
		Payee payee = new Payee(null,
				Set.of(PayeeIdentifier.name("Primor"), PayeeIdentifier.document("12.345.678/0001-90"),
						PayeeIdentifier.account(new CounterpartyAccount("033", "1", "999"))),
				"Primor");

		Payee saved = payees.save(payee);

		assertThat(saved.id()).isNotNull();
		assertThat(saved).isEqualTo(payee.withId(saved.id()));
		assertThat(payees.findById(saved.id())).contains(saved);
		assertThat(payees.findAll()).containsExactly(saved);
	}

	@Test
	void savingReplacesTheIdentifiers() {
		Payee saved = payees.save(Payee.createFor(PayeeIdentifier.name("AURORA"))
			.withIdentifier(PayeeIdentifier.name("AURORAVILANOVA")));

		Payee changed = payees.save(saved.withoutIdentifier(PayeeIdentifier.name("AURORA")).withNickname("Aurora"));

		assertThat(payees.findById(saved.id())).contains(changed);
		assertThat(changed.identifiers()).containsExactly(PayeeIdentifier.name("AURORAVILANOVA"));
		assertThat(changed.nickname()).isEqualTo("Aurora");
	}

	@Test
	void anIdentifierBelongsToOnePayeeInTheDatabaseToo() {
		payees.save(Payee.createFor(PayeeIdentifier.name("AURORA")));

		assertThatThrownBy(() -> payees.save(Payee.createFor(PayeeIdentifier.name("AURORA"))))
			.isInstanceOf(DataAccessException.class);
	}

	@Test
	void deletingAndRecreatingWithTheSameId() {
		Payee saved = payees.save(Payee.createFor(PayeeIdentifier.name("AURORA")).withNickname("Aurora"));

		payees.delete(saved.id());
		assertThat(payees.findById(saved.id())).isEmpty();
		assertThat(jdbc.sql("SELECT count(*) FROM payee_identifier").query(Integer.class).single()).isZero();

		assertThat(payees.save(saved)).isEqualTo(saved);
	}

	@Test
	void aRuleWithEveryConditionGoesAndComesBack() {
		long payeeId = payees.save(Payee.createFor(PayeeIdentifier.name("BELTRANO"))).id();
		Rule rule = new Rule(null, 3, false, Rule.Conditions.builder()
			.payee(payeeId)
			.counterparty(new TextMatch(Op.CONTAINS, "aurora"))
			.description(new TextMatch(Op.IS, "PIX ENVIADO"))
			.channels(Set.of(Channel.PIX, Channel.TED))
			.direction(Direction.OUT)
			.amount(new BigDecimal("50"), new BigDecimal("60.5"))
			.days(1, 10)
			.account(checking.id())
			.document("123.456.789-01")
			.build(), new Rule.Actions("Futebol", market.id(), true));

		Rule saved = rules.save(rule);

		assertThat(saved).isEqualTo(rule.withId(saved.id()));
		assertThat(rules.findById(saved.id())).contains(saved);
	}

	@Test
	void aMinimalRuleAndTheOrder() {
		Rule second = rules.save(new Rule(null, 2, true, Rule.Conditions.builder().direction(Direction.IN).build(),
				new Rule.Actions(null, null, true)));
		Rule first = rules.save(new Rule(null, 1, true, Rule.Conditions.builder().days(5, null).build(),
				new Rule.Actions("Dia 5", null, false)));

		assertThat(rules.findAll()).containsExactly(first, second);

		Rule moved = rules.save(second.withPriority(0));
		assertThat(rules.findAll()).containsExactly(moved, first);

		rules.delete(first.id());
		assertThat(rules.findAll()).containsExactly(moved);
		assertThat(rules.save(first)).isEqualTo(first);
	}

	@Test
	void theTransactionsOfADocumentComeByTheStoredPayeeAndByTheReportedDocumentWithoutTheMask() {
		JdbcTransactionRepository transactions = new JdbcTransactionRepository(jdbc);
		Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		LocalDate day = LocalDate.of(2026, 8, 5);
		Function<String, Transaction> withDocument = document -> transactions
			.save(Transaction.pending(day, Entry.fact(checking, new BigDecimal("-10.00"), day, EntryStatus.POSTED,
					Channel.PIX, "PIX", document == null ? null : new ReportedCounterparty("Primor", document, null, null)),
					suspense));
		Transaction digits = withDocument.apply("12345678000190");
		Transaction masked = withDocument.apply("12.345.678/0001-90");
		Transaction other = withDocument.apply("98765432000110");
		Transaction ofThePayee = withDocument.apply(null);
		Transaction ofAnotherPayee = withDocument.apply(null);
		resolutions.save(ofThePayee.id(), new Resolution(7L, "Primor", PayeeNameSource.REPORTED, "Primor",
				NameSource.REPORTED, null, null, null, null));
		resolutions.save(ofAnotherPayee.id(), new Resolution(8L, "Aurora", PayeeNameSource.REPORTED, "Aurora",
				NameSource.REPORTED, null, null, null, null));

		assertThat(resolutions.transactionsOfDocument("12345678000190", List.of(7L)))
			.containsExactly(digits.id(), masked.id(), ofThePayee.id())
			.doesNotContain(other.id(), ofAnotherPayee.id());
		assertThat(resolutions.transactionsOfDocument("12345678000190", List.of())).containsExactly(digits.id(),
				masked.id());
	}

	@Test
	void theResolutionIsReplacedAndLeavesWithTheTransaction() {
		JdbcTransactionRepository transactions = new JdbcTransactionRepository(jdbc);
		Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		Entry fact = Entry.fact(checking, new BigDecimal("-10.00"), LocalDate.of(2026, 8, 5), EntryStatus.POSTED,
				Channel.PIX, "PIX", null);
		Transaction tx = transactions.save(Transaction.pending(LocalDate.of(2026, 8, 5), fact, suspense));
		Resolution first = new Resolution(null, null, null, "PIX", NameSource.REPORTED, null, null, null, null);
		Resolution second = new Resolution(4L, "Beltrano", PayeeNameSource.NICKNAME, "Futebol", NameSource.RULE, 1L, 2L, 3L,
				"BELTRANO AUGUSTO");

		resolutions.save(tx.id(), first);
		resolutions.save(tx.id(), second);

		assertThat(resolutions.find(tx.id())).contains(second);
		assertThat(resolutions.findByTransactions(List.of(tx.id()))).containsEntry(tx.id(), second).hasSize(1);
		assertThat(jdbc.sql("SELECT count(*) FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", tx.id())
			.query(Integer.class)
			.single()).isEqualTo(1);
		transactions.delete(tx.id());
		assertThat(resolutions.find(tx.id())).isEmpty();
	}

	@Test
	void theUseOfEachRuleIsCountedOncePerTransactionWithTheLatestDate() {
		JdbcTransactionRepository transactions = new JdbcTransactionRepository(jdbc);
		Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		Rule naming = rules.save(new Rule(null, 1, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
				new Rule.Actions("Dia 5", null, false)));
		Rule account = rules.save(new Rule(null, 1, true, Rule.Conditions.builder().direction(Direction.IN).build(),
				new Rule.Actions(null, market.id(), true)));
		Rule unused = rules.save(new Rule(null, 1, true, Rule.Conditions.builder().days(5, 5).build(),
				new Rule.Actions("Nunca", null, false)));
		long[] ids = new long[3];
		LocalDate[] days = { LocalDate.of(2026, 8, 5), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 7, 1) };
		for (int i = 0; i < ids.length; i++) {
			Entry fact = Entry.fact(checking, new BigDecimal("-10.00"), days[i], EntryStatus.POSTED, Channel.PIX, "PIX",
					null);
			ids[i] = transactions.save(Transaction.pending(days[i], fact, suspense)).id();
		}
		// a mesma regra em duas colunas conta uma vez; a regra que sumiu do cadastro não aparece
		resolutions.save(ids[0], new Resolution(null, null, null, "Dia 5", NameSource.RULE, naming.id(), naming.id(), null, null));
		resolutions.save(ids[1], new Resolution(null, null, null, "PIX", NameSource.REPORTED, null, account.id(),
				account.id(), null));
		resolutions.save(ids[2], new Resolution(null, null, null, "Dia 5", NameSource.RULE, naming.id(), 999L, null, null));

		assertThat(resolutions.ruleUses()).containsOnlyKeys(naming.id(), account.id())
			.containsEntry(naming.id(), new ResolutionRepository.RuleUse(2, LocalDate.of(2026, 8, 5)))
			.containsEntry(account.id(), new ResolutionRepository.RuleUse(1, LocalDate.of(2026, 9, 1)))
			.doesNotContainKey(unused.id());
	}

	/**
	 * A chave da contraparte tem índice (#574, etapa 1): a procura por igualdade e por intervalo (os nomes que começam
	 * com outro, o "Juntar?" das etapas seguintes) vai pelo índice, sem varrer a tabela, que cresce com o histórico.
	 */
	@Test
	void theCounterpartyKeyIsSearchedByItsIndex() {
		for (String where : List.of("counterparty_key = :key", "counterparty_key >= :from AND counterparty_key < :to")) {
			List<String> plan = jdbc.sql("EXPLAIN QUERY PLAN SELECT transaction_id FROM transaction_resolution WHERE " + where)
				.query((rs, i) -> rs.getString("detail"))
				.list();

			assertThat(plan).as(where)
				.singleElement()
				.asString()
				.startsWith("SEARCH transaction_resolution USING")
				.contains("INDEX idx_transaction_resolution_counterparty_key");
		}
	}

	@Test
	void dismissalsAreKeptByKindAndAreIdempotent() {
		dismissals.add(Kind.RULE, "REPEATED:X:1");
		dismissals.add(Kind.RULE, "REPEATED:X:1");
		dismissals.add(Kind.JOIN, "JOIN:1:2");

		assertThat(dismissals.findAll(Kind.RULE)).containsExactly("REPEATED:X:1");
		assertThat(dismissals.findAll(Kind.JOIN)).containsExactly("JOIN:1:2");
	}
}
