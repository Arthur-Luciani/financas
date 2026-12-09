package dev.financas.classification.infra.suggestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.application.suggestion.SuggestionCandidateRepository.Scope;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * As leituras das sugestões no SQL (#558, etapa 4): o que o banco devolve contém o que o domínio olha, e as junções
 * com só os candidatos do banco dão o mesmo que com todas as transações.
 */
class SuggestionCandidatesPersistenceTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcTransactionRepository transactions;

	private JdbcSuggestionCandidateRepository candidates;

	private Account checking;

	private Account savings;

	private Account suspense;

	private Account market;

	private List<Account> accounts;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		JdbcAccountRepository repository = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		transactions = new JdbcTransactionRepository(jdbc);
		candidates = new JdbcSuggestionCandidateRepository(jdbc);
		checking = repository.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		savings = repository.save(Account.tracked("Poupança", AccountType.SAVINGS, null, LocalDate.of(2020, 1, 1), 1));
		market = repository.save(Account.category("Mercado", AccountClass.EXPENSE, 0));
		suspense = repository.findSystem(SystemAccount.SUSPENSE);
		accounts = repository.findAll();
	}

	private Transaction pending(Account account, String amount, LocalDate day, ReportedCounterparty counterparty) {
		Entry fact = Entry.fact(account, new BigDecimal(amount), day, EntryStatus.POSTED, Channel.PIX, "PIX",
				counterparty);
		return transactions.save(Transaction.pending(day, fact, suspense));
	}

	private static ReportedCounterparty company(String name) {
		return new ReportedCounterparty(name, null, PersonType.COMPANY, null);
	}

	@Test
	void theJoinCandidatesAreTheWholeGroupsThatHaveAPossiblePair() {
		Transaction out = pending(checking, "-500.00", DAY, company("Joaquim"));
		Transaction in = pending(savings, "500.00", DAY.plusDays(1), company("Joaquim"));
		Transaction old = pending(checking, "-500.00", DAY.minusDays(200), company("Joaquim"));
		pending(checking, "-80.00", DAY, company("Loja"));
		pending(savings, "-80.00", DAY, company("Loja"));
		pending(checking, "33.00", DAY, company("Loja"));
		Transaction farOther = pending(checking, "-33.00", DAY.plusDays(JoinSuggestions.MAX_DAYS + 1), company("Loja"));
		Transaction back = pending(checking, "33.01", DAY.plusDays(JoinSuggestions.MAX_DAYS + 1), company("Loja"));
		Transaction refund = pending(checking, "33.00", DAY.plusDays(2 * JoinSuggestions.MAX_DAYS + 1), company("Loja"));
		// dois fatos juntos: a transação fica de fora, como na busca
		Transaction a = pending(checking, "-70.00", DAY, company("Joaquim"));
		Transaction b = pending(savings, "70.00", DAY, company("Joaquim"));
		transactions.saveAll(List.of(a.join(b, ClassificationSource.MANUAL)), List.of(b.id()));
		// e o fato dela não forma par com outra
		Transaction sameValue = pending(checking, "70.00", DAY.plusDays(1), company("Joaquim"));
		Transaction classified = transactions.save(pending(checking, "-12.34", DAY, company("Mercado"))
			.classify(market, ClassificationSource.MANUAL));
		Transaction arrived = pending(savings, "12.34", DAY.plusDays(4), company("Mercado"));

		List<Long> found = candidates.joinCandidates(JoinSuggestions.MAX_DAYS);

		List<Transaction> all = transactions.findAll();
		List<Long> expected = JoinSuggestions.candidates(all).stream().map(Transaction::id).toList();
		assertThat(found).isEqualTo(expected.stream().sorted().toList());
		assertThat(expected).contains(out.id(), in.id(), old.id(), farOther.id(), refund.id(),
				classified.id(), arrived.id());
		assertThat(found).doesNotContain(back.id(), a.id(), sameValue.id());
		Classifier classifier = Classifier.of(Payees.none(), List.of(), accounts);
		List<Transaction> loaded = transactions.findByIds(found);
		assertThat(JoinSuggestions.find(loaded, classifier, Set.of()))
			.isEqualTo(JoinSuggestions.find(all, classifier, Set.of()))
			.isNotEmpty();
	}

	@Test
	void theCounterpartiesAreTheDistinctOnesOfTheScope() {
		ReportedCounterparty padaria = company("Padaria Pão");
		ReportedCounterparty pessoa = new ReportedCounterparty("Beltrano", "123.456.789-09", PersonType.INDIVIDUAL,
				new CounterpartyAccount("033", "1", "999"));
		ReportedCounterparty soDocumento = new ReportedCounterparty(null, "12345678000190", null, null);
		Transaction manual = transactions.save(pending(checking, "-10.00", DAY.minusDays(300), padaria)
			.classify(market, ClassificationSource.MANUAL));
		Transaction manualAgain = transactions.save(pending(checking, "-11.00", DAY.minusDays(200), padaria)
			.classify(market, ClassificationSource.MANUAL));
		Transaction manualPerson = transactions.save(pending(checking, "-50.00", DAY, pessoa)
			.classify(market, ClassificationSource.MANUAL));
		Transaction manualDocument = transactions.save(pending(checking, "-5.00", DAY, soDocumento)
			.classify(market, ClassificationSource.MANUAL));
		Transaction pendingPerson = pending(checking, "-50.00", DAY.minusDays(2), pessoa);
		Transaction pendingOld = pending(checking, "-8.00", DAY.minusDays(100), padaria);

		assertThat(candidates.counterparties(Scope.manual())).containsExactlyInAnyOrder(padaria, pessoa, soDocumento);
		assertThat(candidates.counterparties(Scope.between(DAY.minusDays(90), DAY)))
			.containsExactlyInAnyOrder(pessoa, soDocumento);
		assertThat(candidates.withCounterpartyNames(Scope.manual(), List.of("Padaria Pão"), false))
			.containsExactly(manual.id(), manualAgain.id());
		assertThat(candidates.withCounterpartyNames(Scope.manual(), List.of("Beltrano"), true))
			.containsExactly(manualPerson.id(), manualDocument.id());
		assertThat(candidates.withCounterpartyNames(Scope.between(DAY.minusDays(90), DAY), List.of("Beltrano"), false))
			.containsExactly(manualPerson.id(), pendingPerson.id());
		assertThat(candidates.withCounterpartyNames(Scope.between(DAY.minusDays(90), DAY).onlyManual(),
				List.of("Beltrano", "Padaria Pão"), true))
			.containsExactly(manualPerson.id(), manualDocument.id());
		assertThat(candidates.counterparties(Scope.between(DAY.minusDays(250), DAY).onlyManual()))
			.containsExactlyInAnyOrder(padaria, pessoa, soDocumento);
		assertThat(candidates.withCounterpartyNames(Scope.between(DAY.minusDays(90), DAY), List.of(), false)).isEmpty();
		assertThat(Objects.requireNonNull(pendingOld.id())).isNotIn(
				candidates.withCounterpartyNames(Scope.between(DAY.minusDays(90), DAY), List.of("Padaria Pão"), true));
	}

	@Test
	void theDismissalsAreReadBySignatureAndByPrefix() {
		JdbcDismissalRepository dismissals = new JdbcDismissalRepository(jdbc);
		dismissals.add(DismissalRepository.Kind.RULE, "REPEATED:PADARIA:3");
		dismissals.add(DismissalRepository.Kind.RULE, "REPEATED:PADARIA:4:10");
		dismissals.add(DismissalRepository.Kind.RULE, "REPEATED:PADARIA PAO:3");
		dismissals.add(DismissalRepository.Kind.RULE, "NEEDS_RULE:payee:1:MIXED_CATEGORIES");
		dismissals.add(DismissalRepository.Kind.RULE, "NEEDS_RULE:payee:12:MIXED_CATEGORIES");
		dismissals.add(DismissalRepository.Kind.JOIN, "JOIN:1:2");
		dismissals.add(DismissalRepository.Kind.JOIN, "JOIN:1:23");

		assertThat(dismissals.findStartingWith(DismissalRepository.Kind.RULE,
				List.of("REPEATED:PADARIA:", "NEEDS_RULE:payee:1:")))
			.containsExactlyInAnyOrder("REPEATED:PADARIA:3", "REPEATED:PADARIA:4:10",
					"NEEDS_RULE:payee:1:MIXED_CATEGORIES");
		assertThat(dismissals.find(DismissalRepository.Kind.JOIN, List.of("JOIN:1:2", "JOIN:9:9")))
			.containsExactly("JOIN:1:2");
		assertThat(dismissals.find(DismissalRepository.Kind.JOIN, List.of())).isEmpty();
		assertThat(JdbcDismissalRepository.next("REPEATED:")).isEqualTo("REPEATED;");
	}
}
