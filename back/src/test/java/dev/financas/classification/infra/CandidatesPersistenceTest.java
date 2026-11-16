package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Candidates.Subject;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.classification.infra.company.JdbcCompanyEntryRepository;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.rule.JdbcCandidateRuleRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.infra.account.JdbcAccountRepository;

/**
 * As candidatas no SQL (#558, etapa 1): a consulta das regras devolve as mesmas que {@link Candidates#mayMatch} sobre
 * a tabela inteira, condição por condição, e as leituras por chave do cadastro trazem só o que foi pedido.
 */
class CandidatesPersistenceTest {

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcRuleRepository rules;

	private JdbcCandidateRuleRepository candidates;

	private JdbcPayeeRepository payees;

	private JdbcAccountRepository accounts;

	private Account checking;

	private Account card;

	private Account market;

	private long beltrano;

	private long aurora;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		rules = new JdbcRuleRepository(jdbc);
		candidates = new JdbcCandidateRuleRepository(jdbc);
		payees = new JdbcPayeeRepository(jdbc);
		accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		card = accounts.save(Account.tracked("Cartão", AccountType.CREDIT_CARD, null, LocalDate.of(2020, 1, 1), 1));
		market = accounts.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		beltrano = payees.save(Payee.createFor(PayeeIdentifier.name("BELTRANO AUGUSTO"))
			.withIdentifier(PayeeIdentifier.document("123.456.789-09"))).id();
		aurora = payees.save(Payee.createFor(PayeeIdentifier.name("AURORAVILANOVA"))
			.withIdentifier(PayeeIdentifier.account(new CounterpartyAccount("033", "1", "999")))).id();
	}

	/** Uma regra de cada condição (e combinações), ligadas e desligadas, de favorecido e sem. */
	private List<Rule> everyCondition() {
		List<Rule.Conditions> conditions = List.of(Rule.Conditions.builder().payee(beltrano).build(),
				Rule.Conditions.builder().payee(aurora).direction(Direction.IN).build(),
				Rule.Conditions.builder().account(checking.id()).build(),
				Rule.Conditions.builder().account(card.id()).build(),
				Rule.Conditions.builder().document("123.456.789-09").build(),
				Rule.Conditions.builder().document("98765432000110").build(),
				Rule.Conditions.builder().direction(Direction.OUT).build(),
				Rule.Conditions.builder().direction(Direction.IN).build(),
				Rule.Conditions.builder().amount(new BigDecimal("50.00"), null).build(),
				Rule.Conditions.builder().amount(null, new BigDecimal("49.99")).build(),
				Rule.Conditions.builder().amount(new BigDecimal("55.00"), new BigDecimal("55.00")).build(),
				Rule.Conditions.builder().amount(new BigDecimal("55.01"), null).build(),
				Rule.Conditions.builder().days(5, null).build(), Rule.Conditions.builder().days(null, 4).build(),
				Rule.Conditions.builder().days(5, 5).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Beltrano Augusto")).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Beltrano")).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "trano")).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "aurora")).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.STARTS_WITH, "Belt")).build(),
				Rule.Conditions.builder().counterparty(new TextMatch(Op.STARTS_WITH, "Augusto")).build(),
				Rule.Conditions.builder().description(new TextMatch(Op.CONTAINS, "pix env")).build(),
				Rule.Conditions.builder().description(new TextMatch(Op.IS, "COMPRA")).build(),
				Rule.Conditions.builder().channels(Set.of(Channel.TED)).build(),
				Rule.Conditions.builder()
					.direction(Direction.OUT)
					.amount(new BigDecimal("10.00"), new BigDecimal("60.00"))
					.days(1, 10)
					.account(checking.id())
					.counterparty(new TextMatch(Op.CONTAINS, "augusto"))
					.build());
		List<Rule> saved = new ArrayList<>();
		int priority = 1;
		for (Rule.Conditions when : conditions) {
			for (boolean enabled : List.of(true, false)) {
				saved.add(rules.save(new Rule(null, priority++, enabled, when, new Rule.Actions(null, market.id(), false))));
			}
		}
		return saved;
	}

	private List<Subject> subjects() {
		return List.of(new Subject(checking.id(), "12345678909", Direction.OUT, new BigDecimal("55.00"), 5,
				"BELTRANO AUGUSTO", "PIX ENVIADO"),
				new Subject(card.id(), null, Direction.IN, new BigDecimal("49.99"), 4, "AURORAVILANOVA", "COMPRA"),
				new Subject(checking.id(), "98765432000110", Direction.IN, new BigDecimal("50.00"), 28, null, null),
				new Subject(card.id(), null, Direction.OUT, new BigDecimal("0.01"), 1, "AUGUSTO BELTRANO", "TED"));
	}

	@Test
	void theSqlReturnsTheSameCandidatesAsTheFilterForEachSubject() {
		List<Rule> all = everyCondition();
		for (Subject subject : subjects()) {
			for (Set<Long> payeeIds : List.of(Set.<Long>of(), Set.of(beltrano), Set.of(beltrano, aurora))) {
				assertThat(candidates.findCandidates(List.of(subject), payeeIds))
					.as("%s com os favorecidos %s", subject, payeeIds)
					.containsExactlyElementsOf(expected(all, List.of(subject), payeeIds));
			}
		}
	}

	@Test
	void theSqlReturnsTheSameCandidatesForManySubjectsAtOnce() {
		List<Rule> all = everyCondition();
		List<Subject> many = new ArrayList<>();
		for (int i = 0; i < 3 * JdbcCandidateRuleRepository.SUBJECTS_PER_QUERY; i++) {
			many.add(new Subject(i % 2 == 0 ? checking.id() : card.id(), null, i % 3 == 0 ? Direction.IN : Direction.OUT,
					BigDecimal.valueOf(i, 2), 1 + i % 28, "PESSOA " + i, null));
		}
		many.addAll(subjects());

		assertThat(candidates.findCandidates(many, Set.of(aurora)))
			.containsExactlyElementsOf(expected(all, many, Set.of(aurora)));
	}

	@Test
	void noSubjectAndNoPayeeIsNoQuery() {
		everyCondition();

		assertThat(candidates.findCandidates(List.of(), Set.of())).isEmpty();
	}

	private static List<Rule> expected(List<Rule> all, List<Subject> subjects, Set<Long> payeeIds) {
		return all.stream().filter(rule -> Candidates.mayMatch(rule, payeeIds, subjects)).toList();
	}

	@Test
	void payeesComeByTheirIdentifiersAndByTheirIds() {
		Payee first = payees.findById(beltrano).orElseThrow();
		Payee second = payees.findById(aurora).orElseThrow();

		assertThat(payees.findOwners(Set.of(PayeeIdentifier.document("12345678909")))).containsExactly(first);
		assertThat(payees.findOwners(Set.of(PayeeIdentifier.name("Auroravilanova"), PayeeIdentifier.name("NINGUEM"),
				PayeeIdentifier.name("BELTRANO AUGUSTO")))).containsExactly(first, second);
		assertThat(payees.findOwners(Set.of(PayeeIdentifier.account(new CounterpartyAccount("033", "1", "999")))))
			.containsExactly(second);
		assertThat(payees.findOwners(Set.of())).isEmpty();
		assertThat(payees.findByIds(List.of(aurora, 999_999L))).containsExactly(second);
	}

	@Test
	void accountsComeByTheirIdsAndTheSystemOnesTogether() {
		assertThat(accounts.findByIds(List.of(market.id(), checking.id(), 999_999L))).extracting(Account::id)
			.containsExactlyInAnyOrder(market.id(), checking.id());
		assertThat(accounts.findSystemAccounts(EnumSet.allOf(SystemAccount.class))).isNotEmpty().allMatch(account -> account.system() != null);
		assertThat(accounts.findSystemAccounts(EnumSet.allOf(SystemAccount.class))).containsExactlyInAnyOrderElementsOf(
				accounts.findAll().stream().filter(account -> account.system() != null).toList());
	}

	@Test
	void companiesComeByTheirCnpjs() {
		JdbcCompanyEntryRepository companies = new JdbcCompanyEntryRepository(jdbc);
		Instant at = Instant.parse("2026-11-01T10:00:00Z");
		companies.save(CompanyEntry.found(new Company("12345678000190", "Primor", "Primor Ltda", "4711302", null), at));
		companies.save(CompanyEntry.notFound("98765432000110", at));
		companies.save(CompanyEntry.found(new Company("11222333000181", "Outra", "Outra SA", null, null), at));

		assertThat(companies.findByCnpjs(List.of("12345678000190", "98765432000110", "00000000000000")))
			.extracting(CompanyEntry::cnpj)
			.containsExactly("12345678000190", "98765432000110");
	}
}
