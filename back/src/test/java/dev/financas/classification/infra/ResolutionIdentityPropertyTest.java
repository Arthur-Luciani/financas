package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.FileSystemUtils;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.infra.resolution.JdbcResolutionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * A identidade da contraparte gravada na resolução (#574, etapa 1; ADR-0055): para transações e cadastros gerados, a
 * identidade lida da resolução gravada ({@code payee:<payee_id>} ou {@code key:<counterparty_key>}) é a que o
 * classificador dá a cada transação ({@link Classifier#identityOf}). Um banco para a classe toda; cada tentativa grava
 * as suas transações.
 */
class ResolutionIdentityPropertyTest {

	/** Nomes que a fonte informa: o mesmo escrito de jeitos diferentes, o cortado, o vazio e o só de pontuação. */
	private static final List<String> NAMES = List.of("Padaria do Zé", "PADARIA DO ZE", "padaria  do-zé*",
			"Rosana Aparecida Dias Lima", "ROSANA APARECIDA DIAS LIM", "Zamp S.A.", "ZAMP SA", "Ünião Ação", "", "  ",
			"***");

	private static final List<String> DOCUMENTS = List.of("12.345.678/0001-90", "98765432000110", "123.456.789-09");

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	private static Path dir;

	private static JdbcClient jdbc;

	private static JdbcTransactionRepository transactions;

	private static JdbcResolutionRepository resolutions;

	private static Account checking;

	private static Account suspense;

	record Tx(int name, int document) {
	}

	record Registered(int name, int document, boolean byName) {
	}

	@BeforeContainer
	static void start() throws IOException {
		dir = Files.createTempDirectory("identidade");
		jdbc = TestDatabase.copyIn(dir);
		transactions = new JdbcTransactionRepository(jdbc);
		resolutions = new JdbcResolutionRepository(jdbc);
		JdbcAccountRepository accounts = new JdbcAccountRepository(jdbc, TestDatabase.JSON);
		checking = accounts.save(Account.tracked("Santander", AccountType.CHECKING, null, LocalDate.of(2020, 1, 1), 0));
		suspense = accounts.findSystem(SystemAccount.SUSPENSE);
	}

	@AfterContainer
	static void stop() throws IOException {
		FileSystemUtils.deleteRecursively(dir);
	}

	@Provide
	Arbitrary<List<Tx>> transactionsToRecord() {
		return Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size()), Arbitraries.integers().between(0, DOCUMENTS.size()))
			.as(Tx::new)
			.list()
			.ofMinSize(1)
			.ofMaxSize(10);
	}

	@Provide
	Arbitrary<List<Registered>> cadastro() {
		return Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1), Arbitraries.integers().between(0, DOCUMENTS.size()),
					Arbitraries.of(true, false))
			.as(Registered::new)
			.list()
			.ofMaxSize(5);
	}

	@Property(tries = 200)
	void theIdentityReadFromTheStoredResolutionIsTheClassifierOne(@ForAll("transactionsToRecord") List<Tx> txs,
			@ForAll("cadastro") List<Registered> registered) {
		Classifier classifier = Classifier.of(new Payees(payees(registered)), List.of(), List.of(checking, suspense));
		Map<Long, Transaction> saved = new LinkedHashMap<>();
		for (Tx t : txs) {
			Transaction tx = transactions.save(Transaction.pending(DAY, Entry.fact(checking, new BigDecimal("-10.00"), DAY,
					EntryStatus.POSTED, Channel.PIX, "PIX ENVIADO", counterparty(t)), suspense));
			resolutions.save(tx.id(), classifier.resolve(tx));
			saved.put(tx.id(), tx);
		}

		Map<Long, Resolution> read = resolutions.findByTransactions(saved.keySet());
		Map<Long, String> stored = new HashMap<>();
		for (Long id : saved.keySet()) {
			stored.put(id, jdbc.sql("""
					SELECT CASE WHEN payee_id IS NOT NULL THEN 'payee:' || payee_id
					    WHEN counterparty_key IS NOT NULL THEN 'key:' || counterparty_key END
					FROM transaction_resolution WHERE transaction_id = :id""")
				.param("id", id)
				.query(String.class)
				.optional()
				.orElse(null));
		}

		for (Transaction tx : saved.values()) {
			String expected = classifier.identityOf(tx);
			assertThat(read.get(tx.id()).identity()).as("a resolução lida de %s", tx.id()).isEqualTo(expected);
			assertThat(stored.get(tx.id())).as("as colunas gravadas de %s", tx.id()).isEqualTo(expected);
		}
	}

	private static ReportedCounterparty counterparty(Tx t) {
		String name = t.name() == NAMES.size() ? null : NAMES.get(t.name());
		String document = t.document() == DOCUMENTS.size() ? null : DOCUMENTS.get(t.document());
		return name == null && document == null ? null : new ReportedCounterparty(name, document, null, null);
	}

	/** Um identificador é de um favorecido só: o repetido fica com o primeiro; o favorecido sem nenhum fica de fora. */
	private static List<Payee> payees(List<Registered> registered) {
		List<Payee> payees = new ArrayList<>();
		Set<PayeeIdentifier> taken = new HashSet<>();
		long id = 1;
		for (Registered r : registered) {
			Set<PayeeIdentifier> own = new TreeSet<>();
			String key = CounterpartyNames.key(NAMES.get(r.name()));
			if (r.byName() && key != null) {
				own.add(PayeeIdentifier.name(NAMES.get(r.name())));
			}
			if (r.document() < DOCUMENTS.size()) {
				own.add(PayeeIdentifier.document(DOCUMENTS.get(r.document())));
			}
			own.removeIf(taken::contains);
			taken.addAll(own);
			if (!own.isEmpty()) {
				payees.add(new Payee(id++, own, null));
			}
		}
		return payees;
	}
}
