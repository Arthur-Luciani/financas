package dev.financas.classification.application.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;

import dev.financas.boot.support.PropertyContext;
import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.payee.ListPayeesUseCase.Filter;
import dev.financas.classification.application.payee.ListPayeesUseCase.MergeSuggestion;
import dev.financas.classification.application.payee.ListPayeesUseCase.Page;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.infra.company.JdbcCompanyEntryRepository;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.classification.infra.suggestion.JdbcDismissalRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * A lista de Favorecidos lida do SQL por página (#574, etapa 2; ADR-0055) é a que a montagem em memória de antes dava
 * ({@link ListPayeesReference}): para históricos e cadastros gerados, cada página, em todos os filtros, com e sem
 * busca e com e sem o favorecido pedido, traz os mesmos itens (nomes, contagens, totais, datas, sugestões, dicas e
 * regras), na mesma ordem, com o mesmo total, o mesmo começo e a mesma contagem do "Juntar?". Um app para a classe; cada
 * tentativa apaga o que a anterior gravou.
 */
class PayeeListPropertyTest {

	/**
	 * Nomes que a fonte informa: o mesmo escrito de jeitos diferentes, o acentuado (a busca em minúsculas do Java), o
	 * cortado (o "Juntar?"), uma cadeia de cortes com o começo de 20 letras (que vale) e o de 19 (que não), o que empata
	 * no nome mostrado, o vazio e o só de pontuação.
	 */
	private static final List<String> NAMES = List.of("Padaria do Zé", "PADARIA DO ZE", "padaria  do-zé*",
			"Água Mineral", "ÁGUA MINERAL", "Rosana Aparecida Dias Lima", "ROSANA APARECIDA DIAS LIM", "Zamp S.A.",
			"Ünião Ação", "Ñandú", "", "  ", "***", "Supermercado Bom Preço Centro", "SUPERMERCADO BOM PRECO CEN",
			"Supermercado Bom Pre", "SUPERMERCADO BOM PR");

	/** Dois CNPJs da mesma empresa (o "Juntar?" pelo CNPJ base), um com ficha guardada; outro CNPJ e um CPF. */
	private static final List<String> DOCUMENTS = List.of("12.345.678/0001-90", "12345678000271", "98765432000110",
			"123.456.789-09");

	/** As buscas: o nome com e sem acento, o documento, a conta da regra, a chave e o que não casa. */
	private static final List<String> QUERIES = List.of("", "padaria", "água", "ÁGUA", "1234", "comida", "zamp s",
			"ñ", "nada que case");

	/**
	 * Um nome que pede regra (ADR-0039) e tem base para a proposta (ADR-0040): na janela, quatro escolhas à mão numa
	 * categoria com o mesmo valor e uma noutra, e a pendente mais recente com o valor das quatro.
	 */
	private static final List<Tx> ASKS_FOR_A_RULE = List.of(new Tx(3, 4, 40, 1, 0), new Tx(4, 4, 30, 1, 0),
			new Tx(3, 4, 20, 1, 0), new Tx(3, 4, 15, 1, 0), new Tx(3, 4, 10, 4, 1), new Tx(4, 4, 1, 1, 2));

	private static PropertyContext app;

	private static JdbcClient jdbc;

	private static TransactionTemplate readOnly;

	private static ListPayeesUseCase listed;

	private static ListPayeesReference reference;

	private static JdbcTransactionRepository transactions;

	private static JdbcPayeeRepository payees;

	private static JdbcRuleRepository rules;

	private static JdbcCompanyEntryRepository companies;

	private static JdbcDismissalRepository dismissals;

	private static Reclassifier reclassifier;

	private static Account checking;

	private static Account suspense;

	private static List<Account> categories;

	private static LocalDate today;

	/** Uma transação: o nome e o documento informados, quantos dias antes de hoje, o valor e a categoria à mão. */
	record Tx(int name, int document, int daysAgo, int cents, int category) {
	}

	/** Um favorecido: pelo nome e/ou pelo documento, com apelido ou não, com regra para uma categoria ou não. */
	record Registered(int name, int document, boolean byName, boolean nickname, int rule) {
	}

	@BeforeContainer
	static void start() throws Exception {
		app = PropertyContext.start();
		jdbc = app.bean(JdbcClient.class);
		readOnly = new TransactionTemplate(app.bean(PlatformTransactionManager.class));
		readOnly.setReadOnly(true);
		listed = app.bean(ListPayeesUseCase.class);
		reference = new ListPayeesReference(app.bean(TransactionRepository.class), app.bean(Reclassifier.class),
				app.bean(DismissalRepository.class), app.bean(Clock.class), app.bean(CompanyNames.class),
				app.bean(PayeeRepository.class), app.bean(TallyRepository.class), app.bean(RuleRepository.class),
				app.bean(EditRulesUseCase.class));
		transactions = new JdbcTransactionRepository(jdbc);
		payees = new JdbcPayeeRepository(jdbc);
		rules = new JdbcRuleRepository(jdbc);
		companies = new JdbcCompanyEntryRepository(jdbc);
		dismissals = new JdbcDismissalRepository(jdbc);
		reclassifier = app.bean(Reclassifier.class);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		categories = List.of(accounts.save(Account.category("Comida e Água", AccountClass.EXPENSE, 0)),
				accounts.save(Account.category("Lazer", AccountClass.EXPENSE, 1)));
		today = LocalDate.now(app.bean(Clock.class));
	}

	@AfterContainer
	static void stop() throws Exception {
		app.close();
	}

	@Provide
	Arbitrary<List<Tx>> history() {
		return Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size()), Arbitraries.integers().between(0, DOCUMENTS.size()),
					Arbitraries.integers().between(0, 200), Arbitraries.integers().between(1, 4),
					Arbitraries.integers().between(0, categories.size()))
			.as(Tx::new)
			.list()
			.ofMaxSize(25);
	}

	@Provide
	Arbitrary<List<Registered>> registry() {
		return Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1),
					Arbitraries.integers().between(0, DOCUMENTS.size()), Arbitraries.of(true, false),
					Arbitraries.of(true, false, false), Arbitraries.integers().between(0, categories.size()))
			.as(Registered::new)
			.list()
			.ofMaxSize(8);
	}

	@Property(tries = 60)
	void eachPageIsTheOneTheInMemoryListGave(@ForAll("history") List<Tx> history,
			@ForAll("registry") List<Registered> registry, @ForAll boolean withCompany,
			@ForAll @IntRange(max = 3) int dismissed, @ForAll boolean asksForARule) {
		clean();
		List<Tx> recorded = new ArrayList<>(history);
		if (asksForARule) {
			recorded.addAll(ASKS_FOR_A_RULE);
		}
		record(recorded, registry, withCompany);
		// "São diferentes" em alguns pares: a sugestão some nos dois lados
		reference(Filter.ALL, "", 1000, 0, null).items()
			.stream()
			.flatMap(item -> item.entry().mergeSuggestions().stream())
			.map(MergeSuggestion::signature)
			.distinct()
			.limit(dismissed)
			.forEach(signature -> dismissals.add(DismissalRepository.Kind.MERGE, signature));
		List<Long> ids = jdbc.sql("SELECT id FROM payee ORDER BY id").query(Long.class).list();
		for (Filter filter : Filter.values()) {
			for (String query : QUERIES) {
				Page all = reference(filter, query, 1000, 0, null);
				assertThat(listed.execute(query, filter, 1000, 0, null)).as("%s, \"%s\", tudo", filter, query)
					.isEqualTo(all);
				int pages = Math.max(1, (all.total() + 1) / 2 + 1);
				for (int offset = 0; offset <= pages * 2; offset += 2) {
					assertThat(listed.execute(query, filter, 2, offset, null))
						.as("%s, \"%s\", a página de 2 em %d", filter, query, offset)
						.isEqualTo(reference(filter, query, 2, offset, null));
				}
				for (Long focus : ids) {
					assertThat(listed.execute(query, filter, 2, 4, focus))
						.as("%s, \"%s\", a página de 2 com o favorecido %d", filter, query, focus)
						.isEqualTo(reference(filter, query, 2, 4, focus));
				}
			}
		}
	}

	private static Page reference(Filter filter, String query, int limit, int offset, Long focus) {
		return readOnly.execute(status -> reference.execute(query, filter, limit, offset, focus));
	}

	private static void clean() {
		for (String table : List.of("payee_merge_dismissed", "rule_suggestion_dismissed", "transaction_resolution",
				"rule", "payee_identifier", "payee", "company", "entry", "ledger_transaction")) {
			jdbc.sql("DELETE FROM " + table).update();
		}
	}

	private static void record(List<Tx> history, List<Registered> registry, boolean withCompany) {
		Instant at = Instant.parse("2026-01-01T00:00:00Z");
		companies.save(CompanyEntry.found(
				new Company("12345678000190", withCompany ? "CAFÉ GRÃO" : null, "GRÃO TORREFAÇÃO LTDA", "5611203"), at));
		companies.save(CompanyEntry.found(
				new Company("98765432000110", null, "N".repeat(Payee.MAX_NICKNAME_LENGTH + 1), "5611203"), at));
		Set<PayeeIdentifier> taken = new HashSet<>();
		for (Registered r : registry) {
			Set<PayeeIdentifier> own = new TreeSet<>();
			if (r.byName() && CounterpartyNames.key(NAMES.get(r.name())) != null) {
				own.add(PayeeIdentifier.name(NAMES.get(r.name())));
			}
			if (r.document() < DOCUMENTS.size()) {
				own.add(PayeeIdentifier.document(DOCUMENTS.get(r.document())));
			}
			own.removeIf(taken::contains);
			taken.addAll(own);
			if (own.isEmpty()) {
				continue;
			}
			Payee payee = payees.save(new Payee(null, own, r.nickname() ? "Apelido " + NAMES.get(r.name()) : null));
			if (r.rule() < categories.size()) {
				rules.save(Rule.of(Rule.Conditions.builder().payee(payee.id()).build(),
						new Rule.Actions(null, categories.get(r.rule()).id(), false)));
			}
		}
		List<Long> ids = new ArrayList<>();
		for (Tx t : history) {
			LocalDate date = today.minusDays(t.daysAgo());
			Transaction tx = Transaction.pending(date, Entry.fact(checking, new BigDecimal(-t.cents() * 10).movePointLeft(2),
					date, EntryStatus.POSTED, Channel.PIX, "PIX ENVIADO", counterparty(t)), suspense);
			if (t.category() < categories.size()) {
				tx = tx.classify(categories.get(t.category()), ClassificationSource.MANUAL);
			}
			ids.add(transactions.save(tx).id());
		}
		reclassifier.refreshResolutions(ids);
	}

	private static ReportedCounterparty counterparty(Tx t) {
		String name = t.name() == NAMES.size() ? null : NAMES.get(t.name());
		String document = t.document() == DOCUMENTS.size() ? null : DOCUMENTS.get(t.document());
		return name == null && document == null ? null : new ReportedCounterparty(name, document, null, null);
	}
}
