package dev.financas.ledger.infra.transaction;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.history.application.TransactionReads;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryRole;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * As transações do Livro com {@link JdbcClient}. Não usa o Spring Data JDBC porque ele apaga e
 * reinsere a coleção filha a cada gravação, e o lançamento de fato precisa de id estável (a
 * revisão da fonte o acha pelo id; o registro de origem se vincula a ele).
 *
 * Os lançamentos são gravados pelo id: juntar e separar só mudam o {@code transaction_id} do fato.
 * O {@link AccountRef} de cada lançamento é remontado pelo join com {@code account} (classe, tipo e
 * código de sistema nunca mudam). Os lançamentos voltam com os de fato primeiro, em ordem de id.
 *
 * <p>
 * Cada carga é uma consulta só (a transação e os lançamentos pela junção), e toda leitura passa pelo
 * {@link TransactionReads} (ADR-0053): na mesma transação do banco, o que já foi lido e não mudou não se relê, e as
 * transações carregadas por qualquer consulta servem às leituras pelo id. Só este repositório grava
 * {@code ledger_transaction} e {@code entry} (sem cascata do banco nelas), e toda gravação esquece, antes de ir ao
 * banco, as consultas e as transações que ela toca; por isso o "depois" de uma gravação é relido do banco (ADR-0016,
 * ADR-0053 item 4), e a transação que ela não toca continua a lida.
 */
@Repository
public class JdbcTransactionRepository implements TransactionRepository {

	/** A transação, os lançamentos e a conta de cada um, numa linha por lançamento (a transação sem lançamento vem só). */
	private static final String SELECT = """
			SELECT t.id AS tx_id, t.date, t.title, t.note, t.extraordinary, t.source,
			    en.id AS entry_id, en.account_id, en.amount, en.posted_on, en.status, en.role, en.channel, en.description,
			    en.counterparty_name, en.counterparty_document, en.counterparty_person_type, en.counterparty_bank,
			    en.counterparty_branch, en.counterparty_account_number, ac.klass, ac.type, ac.system_code
			FROM ledger_transaction t
			LEFT JOIN entry en ON en.transaction_id = t.id
			LEFT JOIN account ac ON ac.id = en.account_id
			WHERE""";

	private static final String ORDER = " ORDER BY t.date, t.id, CASE en.role WHEN 'FACT' THEN 0 ELSE 1 END, en.id";

	/**
	 * As transações pelo id ({@link ById}) no {@link TransactionReads}: uma gravação esquece só as que ela toca (as
	 * gravadas e as apagadas), e as outras lidas na transação do banco ficam. Toda gravação em
	 * {@code ledger_transaction} ou {@code entry} passa por {@link #saveAll} ou {@link #markOpeningBalance}.
	 */
	private static final String KIND = "transaction";

	/**
	 * As consultas ({@link Query}) e as somas sobre os lançamentos no {@link TransactionReads}: dependem de transações
	 * que a gravação não sabe dizer quais, e toda gravação as esquece inteiras.
	 */
	private static final String QUERY_KIND = "transaction-query";

	/**
	 * O lote de quem passa por todas ({@link #findBatch}, {@link #findPendingBatch}): as transações dele ficam para as
	 * leituras pelo id (o "antes" do histórico, a gravação do lote), e o lote seguinte esquece as do anterior, para que
	 * quem passa pelo livro inteiro numa transação do banco não o segure todo (#565, etapa 6).
	 */
	private static final String LOT_KIND = "transaction-lot";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem transação do Spring (os testes de repositório): toda leitura vai ao banco. */
	public JdbcTransactionRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcTransactionRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	/** A leitura de uma transação pelo id, no {@link TransactionReads}. */
	private record ById(long id) {
	}

	/** Uma consulta, pelo nome e pelos argumentos, no {@link TransactionReads}. */
	private record Query(String name, List<Object> args) {

		Query(String name, Object... args) {
			this(name, Arrays.asList(args));
		}

	}

	@Override
	public Optional<Transaction> findById(long id) {
		return byIds(List.of(id)).values().stream().findFirst();
	}

	@Override
	public Optional<Transaction> findByEntryId(long entryId) {
		return findByEntryIds(List.of(entryId)).stream().findFirst();
	}

	/** Numa consulta por pedaço de ids (o desfazer e a sincronização, #565). */
	@Override
	public List<Transaction> findByEntryIds(Collection<Long> entryIds) {
		List<Long> distinct = entryIds.stream().distinct().sorted().toList();
		return cached(new Query("byEntryIds", distinct), () -> {
			List<Transaction> found = new ArrayList<>();
			for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
				List<Long> chunk = distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY));
				found.addAll(load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.id IN (:ids))",
						spec -> spec.param("ids", chunk)));
			}
			// a transação com lançamentos em dois pedaços vem uma vez só
			Set<Long> seen = new HashSet<>();
			return found.stream().filter(tx -> seen.add(tx.id())).toList();
		});
	}

	@Override
	public List<Transaction> findByPeriod(LocalDate from, LocalDate to, Long accountId) {
		String where = "t.date BETWEEN :from AND :to";
		if (accountId != null) {
			where += " AND t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)";
		}
		String filter = where;
		return cached(new Query("byPeriod", from, to, accountId), () -> load(filter, spec -> {
			StatementSpec with = spec.param("from", from.toString()).param("to", to.toString());
			return accountId == null ? with : with.param("account", accountId);
		}));
	}

	/** Quantos ids por consulta: o {@code IN (…)} não passa do teto de parâmetros do SQLite. */
	static final int IDS_PER_QUERY = 400;

	@Override
	public List<Transaction> findByIds(Collection<Long> ids) {
		List<Transaction> found = new ArrayList<>(byIds(ids).values());
		found.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::id));
		return found;
	}

	/**
	 * As transações pelo id, na ordem dos ids: as que esta transação do banco já leu saem do {@link TransactionReads},
	 * e as outras vêm numa consulta por pedaço de ids.
	 */
	private Map<Long, Transaction> byIds(Collection<Long> ids) {
		Map<ById, Transaction> found = reads.readAll(KIND, ids.stream().map(ById::new).toList(), missing -> {
			List<Long> distinct = missing.stream().map(ById::id).toList();
			Map<ById, Transaction> loaded = new HashMap<>();
			for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
				List<Long> chunk = distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY));
				load("t.id IN (:ids)", spec -> spec.param("ids", chunk))
					.forEach(tx -> loaded.put(new ById(tx.id()), tx));
			}
			return loaded;
		});
		Map<Long, Transaction> byId = new LinkedHashMap<>();
		found.forEach((key, tx) -> byId.put(key.id(), tx));
		return byId;
	}

	/**
	 * O resultado da consulta {@code query} nesta transação do banco, ou o que {@code loader} trouxer; as transações
	 * que vierem ficam também para as leituras pelo id.
	 */
	private List<Transaction> cached(Query query, Supplier<List<Transaction>> loader) {
		return reads.read(QUERY_KIND, query, () -> {
			List<Transaction> loaded = List.copyOf(loader.get());
			Map<ById, Transaction> byId = new HashMap<>();
			loaded.forEach(tx -> byId.put(new ById(tx.id()), tx));
			reads.readAll(KIND, byId.keySet(), missing -> byId);
			return loaded;
		});
	}

	/** Uma leitura sobre as tabelas das transações que não devolve transações (somas, datas, contagens). */
	private <T> T cachedValue(Query query, Supplier<T> loader) {
		return reads.read(QUERY_KIND, query, loader);
	}

	@Override
	public List<Transaction> findAll() {
		// o livro inteiro não fica na transação do banco (#565)
		return load("1 = 1", spec -> spec);
	}

	/** O lote que acabou de vir do banco fica para as leituras pelo id, no lugar do anterior ({@link #LOT_KIND}). */
	private List<Transaction> lot(List<Transaction> loaded) {
		List<ById> previous = reads.read(LOT_KIND, LOT_KIND, List::<ById>of);
		reads.wrote(KIND, previous);
		reads.wrote(LOT_KIND);
		Map<ById, Transaction> byId = new LinkedHashMap<>();
		loaded.forEach(tx -> byId.put(new ById(tx.id()), tx));
		List<ById> ids = List.copyOf(byId.keySet());
		reads.read(LOT_KIND, LOT_KIND, () -> ids);
		reads.readAll(KIND, ids, missing -> byId);
		return loaded;
	}

	@Override
	public List<Transaction> findBatch(long afterId, int limit) {
		return lot(byId(load(
				"t.id IN (SELECT b.id FROM ledger_transaction b WHERE b.id > :after ORDER BY b.id LIMIT :limit)",
				spec -> spec.param("after", afterId).param("limit", limit))));
	}

	@Override
	public List<Transaction> findPendingBatch(long afterId, int limit) {
		// parte da conta "A classificar" (cadastro) para os lançamentos dela, pelo índice da conta
		return lot(byId(load("""
				t.id IN (SELECT DISTINCT x.transaction_id FROM account a CROSS JOIN entry x ON x.account_id = a.id
				    WHERE a.system_code = :suspense AND x.transaction_id > :after
				    ORDER BY x.transaction_id LIMIT :limit)""",
				spec -> spec.param("suspense", SystemAccount.SUSPENSE.name())
					.param("after", afterId)
					.param("limit", limit))));
	}

	/** Procuras por consulta: três parâmetros cada, abaixo do teto do SQLite. */
	private static final int LOOKUPS_PER_QUERY = 100;

	@Override
	public List<Transaction> findByFacts(Collection<FactLookup> lookups) {
		List<FactLookup> distinct = lookups.stream().distinct().toList();
		Map<Long, Transaction> found = new HashMap<>();
		for (int from = 0; from < distinct.size(); from += LOOKUPS_PER_QUERY) {
			List<FactLookup> chunk = distinct.subList(from, Math.min(distinct.size(), from + LOOKUPS_PER_QUERY));
			List<Object> key = new ArrayList<>();
			chunk.forEach(lookup -> key.addAll(List.of(lookup.accountId(), cents(lookup.amount()), lookup.upTo())));
			byFacts(chunk, key).stream()
				.filter(tx -> chunk.stream().anyMatch(lookup -> matches(tx, lookup)))
				.forEach(tx -> found.put(tx.id(), tx));
		}
		return found.values()
			.stream()
			.sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::id))
			.toList();
	}

	/**
	 * As transações com um fato de mesmo valor em centavos, até o dia, na conta de alguma das procuras: o valor pelo
	 * índice parcial da V24, as procuras numa lista {@code VALUES} percorrida primeiro ({@code CROSS JOIN}).
	 */
	private List<Transaction> byFacts(List<FactLookup> chunk, List<Object> key) {
		List<String> rows = new ArrayList<>();
		for (int i = 0; i < chunk.size(); i++) {
			rows.add("(:c%1$d, :d%1$d, :a%1$d)".formatted(i));
		}
		return cached(new Query("byFacts", key), () -> load("t.id IN (SELECT e.transaction_id FROM (VALUES "
				+ String.join(", ", rows) + """
				) k CROSS JOIN entry e WHERE e.role = 'FACT'
				    AND CAST(round(abs(e.amount) * 100) AS INTEGER) = k.column1 AND e.posted_on <= k.column2
				    AND e.account_id = k.column3)""", spec -> {
					StatementSpec with = spec;
					for (int i = 0; i < chunk.size(); i++) {
						FactLookup lookup = chunk.get(i);
						with = with.param("c" + i, cents(lookup.amount()))
							.param("d" + i, lookup.upTo().toString())
							.param("a" + i, lookup.accountId());
					}
					return with;
				}));
	}

	/**
	 * A transação responde à procura como a consulta de uma procura só: um fato na conta com o valor em centavos e o
	 * dia (o que o SQL filtrou), e um fato na conta com o valor exato, de sinal (o que o domínio confere).
	 */
	private static boolean matches(Transaction tx, FactLookup lookup) {
		long cents = cents(lookup.amount());
		boolean bySql = tx.facts()
			.stream()
			.anyMatch(fact -> fact.account().id() == lookup.accountId() && cents(fact.amount()) == cents
					&& !fact.postedOn().isAfter(lookup.upTo()));
		return bySql && tx.facts()
			.stream()
			.anyMatch(fact -> fact.account().id() == lookup.accountId() && fact.amount().compareTo(lookup.amount()) == 0);
	}

	/** O valor absoluto em centavos, como o índice da V24 o guarda. */
	private static long cents(BigDecimal amount) {
		return amount.abs().movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
	}

	private static List<Transaction> byId(List<Transaction> txs) {
		return txs.stream().sorted(Comparator.comparing(Transaction::id)).toList();
	}

	@Override
	public List<Transaction> findByAccount(long accountId) {
		return cached(new Query("byAccount", accountId),
				() -> load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)",
						spec -> spec.param("account", accountId)));
	}

	/**
	 * Confere antes de gravar e grava sem ler no meio. As conferências usam o estado de agora das transações
	 * envolvidas (o que esta transação do banco já leu delas, ou uma consulta só): nenhum lançamento vem de uma
	 * transação de fora da gravação, e nenhum fato sai de uma transação sem ir para outra. Depois grava cada transação e
	 * os seus lançamentos (o fato que veio de outra muda de {@code transaction_id}), apaga as contrapartidas que saíram
	 * e as transações apagadas com o que sobrou nelas, e relê o que foi gravado numa consulta só (#565).
	 */
	@Override
	public List<Transaction> saveAll(List<Transaction> transactions, Collection<Long> deletedIds) {
		Set<Long> involved = new HashSet<>(deletedIds);
		transactions.stream().map(Transaction::id).filter(Objects::nonNull).forEach(involved::add);
		Map<Long, Transaction> current = byIds(involved);
		requireNoEntryFromOutside(transactions, involved, current);
		List<Long> left = entriesThatLeave(transactions, current);
		reads.wrote(QUERY_KIND);
		reads.wrote(KIND, involved.stream().map(ById::new).toList());
		List<Long> savedIds = new ArrayList<>();
		for (Transaction tx : transactions) {
			long id = saveHeader(tx);
			for (Entry entry : tx.entries()) {
				saveEntry(id, entry);
			}
			savedIds.add(id);
		}
		for (int from = 0; from < left.size(); from += IDS_PER_QUERY) {
			jdbc.sql("DELETE FROM entry WHERE id IN (:ids)")
				.param("ids", left.subList(from, Math.min(left.size(), from + IDS_PER_QUERY)))
				.update();
		}
		List<Long> deleted = deletedIds.stream().distinct().toList();
		for (int from = 0; from < deleted.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = deleted.subList(from, Math.min(deleted.size(), from + IDS_PER_QUERY));
			jdbc.sql("DELETE FROM entry WHERE transaction_id IN (:ids)").param("ids", chunk).update();
			jdbc.sql("DELETE FROM ledger_transaction WHERE id IN (:ids)").param("ids", chunk).update();
		}
		// o que o banco apaga em cascata com elas (a resolução) também é esquecido
		reads.wrote(TransactionReads.GONE_WITH_TRANSACTION, deleted);
		// as novas também: o id dado pelo banco pode ter sido lido antes como não achado
		reads.wrote(KIND, savedIds.stream().map(ById::new).toList());
		// relidas do banco (a gravação as esqueceu) numa consulta só, na ordem em que vieram; as apagadas vão junto e
		// ficam sabidas como não achadas (o depois delas no histórico, ADR-0016), sem outra consulta
		List<Long> reread = new ArrayList<>(savedIds);
		reread.addAll(deleted);
		Map<Long, Transaction> saved = byIds(reread);
		return savedIds.stream().map(id -> Objects.requireNonNull(saved.get(id), "transação gravada")).toList();
	}

	/**
	 * O lançamento que já está gravado em outra transação só muda se ela também está nesta gravação. O dono de cada
	 * lançamento sai do estado de agora das envolvidas; só o lançamento que não está em nenhuma delas é procurado no
	 * banco (e, achado, é o erro).
	 */
	private void requireNoEntryFromOutside(List<Transaction> transactions, Set<Long> involved,
			Map<Long, Transaction> current) {
		Map<Long, Long> owners = new HashMap<>();
		current.values().forEach(tx -> tx.entries().forEach(entry -> owners.put(entry.id(), tx.id())));
		Map<Long, Transaction> byEntry = new LinkedHashMap<>();
		for (Transaction tx : transactions) {
			tx.entries().stream().map(Entry::id).filter(Objects::nonNull).forEach(entryId -> byEntry.put(entryId, tx));
		}
		List<Long> unknown = byEntry.keySet().stream().filter(entryId -> !owners.containsKey(entryId)).toList();
		for (int from = 0; from < unknown.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = unknown.subList(from, Math.min(unknown.size(), from + IDS_PER_QUERY));
			jdbc.sql("SELECT id, transaction_id FROM entry WHERE id IN (:ids)")
				.param("ids", chunk)
				.query((rs, i) -> owners.put(rs.getLong("id"), rs.getLong("transaction_id")))
				.list();
		}
		byEntry.forEach((entryId, tx) -> {
			Long owner = owners.get(entryId);
			if (owner != null && !owner.equals(tx.id()) && !involved.contains(owner)) {
				throw new IllegalStateException("O lançamento " + entryId + " está na transação " + owner
						+ ", que não faz parte desta gravação");
			}
		});
	}

	/**
	 * As contrapartidas que saem das transações gravadas: as que cada uma tem agora e que não ficam em nenhuma das
	 * gravadas (a que vai para outra transação da gravação muda de {@code transaction_id}, não sai). Um fato nunca sai
	 * sem ir para outra.
	 */
	private static List<Long> entriesThatLeave(List<Transaction> transactions, Map<Long, Transaction> current) {
		Set<Long> kept = new HashSet<>();
		transactions.forEach(tx -> tx.entries().stream().map(Entry::id).filter(Objects::nonNull).forEach(kept::add));
		List<Long> left = new ArrayList<>();
		for (Transaction tx : transactions) {
			Transaction now = tx.id() == null ? null : current.get(tx.id());
			if (now == null) {
				continue;
			}
			for (Entry entry : now.entries()) {
				if (kept.contains(entry.id())) {
					continue;
				}
				if (entry.role() == EntryRole.FACT) {
					throw new IllegalStateException("O lançamento de fato " + entry.id() + " sairia da transação "
							+ tx.id() + " sem ir para outra: fatos não se apagam");
				}
				left.add(entry.id());
			}
		}
		return left;
	}

	@Override
	public List<Transaction> findOpeningCandidates(long accountId) {
		return cached(new Query("openingCandidates", accountId), () -> load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)"
				+ " AND t.id IN (SELECT y.transaction_id FROM entry y JOIN account s ON s.id = y.account_id"
				+ " WHERE s.system_code = 'OPENING_BALANCE')", spec -> spec.param("account", accountId)));
	}

	@Override
	public Optional<LocalDate> firstPostedOnExcept(long accountId, Collection<Long> excluded) {
		if (excluded.isEmpty()) {
			return firstPostedOn(accountId);
		}
		List<Long> sorted = excluded.stream().distinct().sorted().toList();
		return cachedValue(new Query("firstPostedOnExcept", accountId, sorted), () -> jdbc
			.sql("SELECT min(posted_on) FROM entry WHERE account_id = :account AND status <> 'REMOVED'"
					+ " AND transaction_id NOT IN (:excluded)")
			.param("account", accountId)
			.param("excluded", sorted)
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single());
	}

	@Override
	public List<Transaction> findOpeningBalances(long accountId) {
		return cached(new Query("openingBalances", accountId),
				() -> load("t.opening_balance_of = :account", spec -> spec.param("account", accountId)));
	}

	@Override
	public Set<Long> openingBalancesAmong(Collection<Long> ids) {
		List<Long> distinct = ids.stream().distinct().sorted().toList();
		if (distinct.isEmpty()) {
			return Set.of();
		}
		return cachedValue(new Query("openingBalancesAmong", distinct), () -> {
			Set<Long> found = new HashSet<>();
			for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
				found.addAll(jdbc
					.sql("SELECT id FROM ledger_transaction WHERE id IN (:ids) AND opening_balance_of IS NOT NULL")
					.param("ids", distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY)))
					.query(Long.class)
					.list());
			}
			return Set.copyOf(found);
		});
	}

	@Override
	public Transaction saveOpeningBalance(long accountId, Transaction opening) {
		Transaction saved = save(opening);
		markOpeningBalance(saved.id(), accountId);
		return saved;
	}

	/** Marca a transação gravada como o saldo de abertura da conta (o desfazer a recria sem a marca). */
	public void markOpeningBalance(long id, long accountId) {
		reads.wrote(QUERY_KIND);
		reads.wrote(KIND, List.of(new ById(id)));
		jdbc.sql("UPDATE ledger_transaction SET opening_balance_of = :account WHERE id = :id")
			.param("account", accountId)
			.param("id", id)
			.update();
	}

	@Override
	public BigDecimal balance(long accountId, LocalDate date, BalanceMode mode) {
		return balances(accountId, List.of(date), mode).get(date);
	}

	/**
	 * A soma, em centavos inteiros (exata): o sum() do SQLite sobre TEXT passaria por REAL (ponto flutuante), e
	 * {@code round(valor * 100)} devolve o centavo exato de um valor de duas casas.
	 */
	static final String CENTS = "CAST(round(e.amount * 100) AS INTEGER)";

	@Override
	public Map<LocalDate, BigDecimal> balances(long accountId, Collection<LocalDate> dates, BalanceMode mode) {
		List<LocalDate> distinct = dates.stream().distinct().toList();
		return cachedValue(new Query("balances", accountId, distinct, mode),
				() -> java.util.Collections.unmodifiableMap(loadBalances(accountId, distinct, mode)));
	}

	private Map<LocalDate, BigDecimal> loadBalances(long accountId, List<LocalDate> distinct, BalanceMode mode) {
		String statuses = mode == BalanceMode.WITH_PENDING ? "('POSTED', 'PENDING')" : "('POSTED')";
		Map<LocalDate, BigDecimal> found = new LinkedHashMap<>();
		for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
			List<String> chunk = distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY))
				.stream()
				.map(LocalDate::toString)
				.toList();
			jdbc.sql("SELECT d.day, (SELECT sum(" + CENTS + ") FROM entry e WHERE e.account_id = :account"
					+ " AND e.posted_on <= d.day AND e.status IN " + statuses + ") AS cents"
					+ " FROM (SELECT value AS day FROM json_each(:days)) d")
				.param("account", accountId)
				.param("days", "[" + chunk.stream().map(day -> "\"" + day + "\"").collect(Collectors.joining(",")) + "]")
				.query((rs, i) -> found.put(LocalDate.parse(rs.getString("day")),
						BigDecimal.valueOf(rs.getLong("cents"), 2)))
				.list();
		}
		return found;
	}

	@Override
	public Optional<LocalDate> firstPostedOn(long accountId) {
		return cachedValue(new Query("firstPostedOn", accountId), () -> jdbc
			.sql("SELECT min(posted_on) FROM entry WHERE account_id = :account AND status <> 'REMOVED'")
			.param("account", accountId)
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single());
	}

	@Override
	public Optional<LocalDate> lastPostedOn(long accountId, LocalDate upTo) {
		return cachedValue(new Query("lastPostedOn", accountId, upTo), () -> jdbc
			.sql("SELECT max(posted_on) FROM entry WHERE account_id = :account AND posted_on <= :upTo")
			.param("account", accountId)
			.param("upTo", upTo.toString())
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single());
	}

	@Override
	public boolean hasEntries(long accountId) {
		return cachedValue(new Query("hasEntries", accountId), () -> jdbc
			.sql("SELECT count(*) FROM entry WHERE account_id = :account")
			.param("account", accountId)
			.query(Integer.class)
			.single() > 0);
	}

	/** As contas dadas que têm algum lançamento, numa consulta por pedaço de ids (o desfazer, #565). */
	@Override
	public Set<Long> accountsWithEntries(Collection<Long> accountIds) {
		List<Long> all = accountIds.stream().distinct().sorted().toList();
		return cachedValue(new Query("accountsWithEntries", all), () -> {
			Set<Long> found = new HashSet<>();
			for (int from = 0; from < all.size(); from += IDS_PER_QUERY) {
				found.addAll(jdbc.sql("SELECT DISTINCT account_id FROM entry WHERE account_id IN (:ids)")
					.param("ids", all.subList(from, Math.min(all.size(), from + IDS_PER_QUERY)))
					.query(Long.class)
					.list());
			}
			return Set.copyOf(found);
		});
	}

	@Override
	public Map<Long, Map<LocalDate, BigDecimal>> balancesOf(Map<Long, ? extends Collection<LocalDate>> datesByAccount,
			BalanceMode mode) {
		// os pares (conta, dia), em ordem: a mesma pergunta é a mesma chave na transação do banco
		List<List<Object>> pairs = new ArrayList<>();
		new java.util.TreeMap<>(datesByAccount).forEach((account, dates) -> dates.stream()
			.distinct()
			.sorted()
			.forEach(day -> pairs.add(List.of(account, day))));
		return cachedValue(new Query("balancesOf", pairs, mode), () -> {
			String statuses = mode == BalanceMode.WITH_PENDING ? "('POSTED', 'PENDING')" : "('POSTED')";
			Map<Long, Map<LocalDate, BigDecimal>> found = new LinkedHashMap<>();
			for (int from = 0; from < pairs.size(); from += IDS_PER_QUERY) {
				String json = pairs.subList(from, Math.min(pairs.size(), from + IDS_PER_QUERY))
					.stream()
					.map(pair -> "[" + pair.get(0) + ",\"" + pair.get(1) + "\"]")
					.collect(Collectors.joining(",", "[", "]"));
				jdbc.sql("SELECT p.account, p.day, (SELECT sum(" + CENTS + ") FROM entry e WHERE e.account_id = p.account"
						+ " AND e.posted_on <= p.day AND e.status IN " + statuses + ") AS cents"
						+ " FROM (SELECT json_extract(value, '$[0]') AS account, json_extract(value, '$[1]') AS day"
						+ " FROM json_each(:pairs)) p")
					.param("pairs", json)
					.query((rs, i) -> found.computeIfAbsent(rs.getLong("account"), account -> new LinkedHashMap<>())
						.put(LocalDate.parse(rs.getString("day")), BigDecimal.valueOf(rs.getLong("cents"), 2)))
					.list();
			}
			Map<Long, Map<LocalDate, BigDecimal>> unmodifiable = new LinkedHashMap<>();
			found.forEach((account, balances) -> unmodifiable.put(account, java.util.Collections.unmodifiableMap(balances)));
			return java.util.Collections.unmodifiableMap(unmodifiable);
		});
	}

	@Override
	public Map<Long, LocalDate> firstPostedOnOf(Collection<Long> accountIds) {
		List<Long> all = accountIds.stream().distinct().sorted().toList();
		return cachedValue(new Query("firstPostedOnOf", all), () -> postedOnByAccount(all,
				"SELECT account_id, min(posted_on) AS day FROM entry WHERE account_id IN (:ids) AND status <> 'REMOVED'"
						+ " GROUP BY account_id",
				spec -> spec));
	}

	@Override
	public Map<Long, LocalDate> lastPostedOnOf(Collection<Long> accountIds, LocalDate upTo) {
		List<Long> all = accountIds.stream().distinct().sorted().toList();
		return cachedValue(new Query("lastPostedOnOf", all, upTo), () -> postedOnByAccount(all,
				"SELECT account_id, max(posted_on) AS day FROM entry WHERE account_id IN (:ids) AND posted_on <= :upTo"
						+ " GROUP BY account_id",
				spec -> spec.param("upTo", upTo.toString())));
	}

	/** Um dia por conta ({@code account_id}, {@code day}), numa consulta por pedaço de ids. */
	private Map<Long, LocalDate> postedOnByAccount(List<Long> all, String sql, UnaryOperator<StatementSpec> params) {
		Map<Long, LocalDate> found = new LinkedHashMap<>();
		for (int from = 0; from < all.size(); from += IDS_PER_QUERY) {
			params.apply(jdbc.sql(sql).param("ids", all.subList(from, Math.min(all.size(), from + IDS_PER_QUERY))))
				.query((rs, i) -> found.put(rs.getLong("account_id"), LocalDate.parse(rs.getString("day"))))
				.list();
		}
		return java.util.Collections.unmodifiableMap(found);
	}

	@Override
	public boolean hasEntriesAfter(long accountId, LocalDate date) {
		return cachedValue(new Query("hasEntriesAfter", accountId, date), () -> jdbc
			.sql("SELECT count(*) FROM entry WHERE account_id = :account AND posted_on > :date"
					+ " AND status <> 'REMOVED'")
			.param("account", accountId)
			.param("date", date.toString())
			.query(Integer.class)
			.single() > 0);
	}

	/** Grava a linha da transação e devolve o id; com id, como o lançamento ({@link #saveEntry}), o {@code UPDATE} primeiro. */
	private long saveHeader(Transaction tx) {
		if (tx.id() != null && jdbc.sql("""
					UPDATE ledger_transaction SET date = :date, title = :title, note = :note,
					    extraordinary = :extraordinary, source = :source
					WHERE id = :id""")
				.param("id", tx.id())
				.param("date", tx.date().toString())
				.param("title", tx.title())
				.param("note", tx.note())
				.param("extraordinary", tx.extraordinary() ? 1 : 0)
				.param("source", tx.source() == null ? null : tx.source().name())
				.update() > 0) {
			return tx.id();
		}
		KeyHolder key = new GeneratedKeyHolder();
		jdbc.sql("""
				INSERT INTO ledger_transaction (id, date, title, note, extraordinary, source)
				VALUES (:id, :date, :title, :note, :extraordinary, :source)""")
			.param("id", tx.id())
			.param("date", tx.date().toString())
			.param("title", tx.title())
			.param("note", tx.note())
			.param("extraordinary", tx.extraordinary() ? 1 : 0)
			.param("source", tx.source() == null ? null : tx.source().name())
			.update(key);
		return tx.id() != null ? tx.id() : key.getKey().longValue();
	}

	/**
	 * Grava o lançamento na transação (movendo-o, se estava em outra) e devolve o id. Com id, tenta o {@code UPDATE}
	 * primeiro e só insere se ele não achou a linha: sem uma leitura por lançamento para saber se ele existe (#565).
	 */
	private long saveEntry(long transactionId, Entry entry) {
		if (entry.id() != null && entryParams(jdbc.sql("""
				UPDATE entry SET transaction_id = :tx, account_id = :account, amount = :amount, posted_on = :postedOn,
				    status = :status, role = :role, channel = :channel, description = :description,
				    counterparty_name = :cpName, counterparty_document = :cpDocument,
				    counterparty_person_type = :cpPersonType, counterparty_bank = :cpBank,
				    counterparty_branch = :cpBranch, counterparty_account_number = :cpNumber
				WHERE id = :id"""), transactionId, entry).update() > 0) {
			return entry.id();
		}
		KeyHolder key = new GeneratedKeyHolder();
		entryParams(jdbc.sql("""
				INSERT INTO entry (id, transaction_id, account_id, amount, posted_on, status, role, channel, description,
				    counterparty_name, counterparty_document, counterparty_person_type, counterparty_bank,
				    counterparty_branch, counterparty_account_number)
				VALUES (:id, :tx, :account, :amount, :postedOn, :status, :role, :channel, :description, :cpName,
				    :cpDocument, :cpPersonType, :cpBank, :cpBranch, :cpNumber)"""), transactionId, entry).update(key);
		return entry.id() != null ? entry.id() : key.getKey().longValue();
	}

	private static StatementSpec entryParams(StatementSpec spec, long transactionId, Entry entry) {
		ReportedCounterparty cp = entry.counterparty();
		CounterpartyAccount cpAccount = cp == null ? null : cp.account();
		return spec.param("id", entry.id())
			.param("tx", transactionId)
			.param("account", entry.account().id())
			.param("amount", entry.amount().toPlainString())
			.param("postedOn", entry.postedOn().toString())
			.param("status", entry.status().name())
			.param("role", entry.role().name())
			.param("channel", entry.channel() == null ? null : entry.channel().name())
			.param("description", entry.description())
			.param("cpName", cp == null ? null : cp.name())
			.param("cpDocument", cp == null ? null : cp.document())
			.param("cpPersonType", cp == null || cp.personType() == null ? null : cp.personType().name())
			.param("cpBank", cpAccount == null ? null : cpAccount.bank())
			.param("cpBranch", cpAccount == null ? null : cpAccount.branch())
			.param("cpNumber", cpAccount == null ? null : cpAccount.number());
	}

	/**
	 * As transações que satisfazem {@code where} (sobre {@code ledger_transaction t}), por data e id, numa consulta
	 * só: os lançamentos vêm pela junção, um por linha, os de fato primeiro.
	 */
	private List<Transaction> load(String where, UnaryOperator<StatementSpec> params) {
		Map<Long, Header> headers = new LinkedHashMap<>();
		Map<Long, List<Entry>> entries = new HashMap<>();
		params.apply(jdbc.sql(SELECT + " " + where + ORDER)).query((rs, i) -> {
			long id = rs.getLong("tx_id");
			if (!headers.containsKey(id)) {
				headers.put(id, header(rs));
			}
			List<Entry> ofTransaction = entries.computeIfAbsent(id, k -> new ArrayList<>());
			if (rs.getObject("entry_id") != null) {
				ofTransaction.add(entry(rs));
			}
			return id;
		}).list();
		List<Transaction> result = new ArrayList<>();
		headers.forEach((id, h) -> result.add(new Transaction(id, h.date(), entries.get(id), h.title(), h.note(),
				h.extraordinary(), h.source())));
		return result;
	}

	private static Header header(ResultSet rs) throws SQLException {
		String source = rs.getString("source");
		return new Header(LocalDate.parse(rs.getString("date")), rs.getString("title"), rs.getString("note"),
				rs.getInt("extraordinary") == 1, source == null ? null : ClassificationSource.valueOf(source));
	}

	private static Entry entry(ResultSet rs) throws SQLException {
		String system = rs.getString("system_code");
		AccountRef account = new AccountRef(rs.getLong("account_id"), AccountClass.valueOf(rs.getString("klass")),
				AccountType.valueOf(rs.getString("type")), system == null ? null : SystemAccount.valueOf(system));
		String channel = rs.getString("channel");
		return new Entry(rs.getLong("entry_id"), account, new BigDecimal(rs.getString("amount")),
				LocalDate.parse(rs.getString("posted_on")), EntryStatus.valueOf(rs.getString("status")),
				EntryRole.valueOf(rs.getString("role")), channel == null ? null : Channel.valueOf(channel),
				rs.getString("description"), counterparty(rs));
	}

	private static ReportedCounterparty counterparty(ResultSet rs) throws SQLException {
		String name = rs.getString("counterparty_name");
		String document = rs.getString("counterparty_document");
		String personType = rs.getString("counterparty_person_type");
		String bank = rs.getString("counterparty_bank");
		String branch = rs.getString("counterparty_branch");
		String number = rs.getString("counterparty_account_number");
		CounterpartyAccount account = bank == null && branch == null && number == null ? null
				: new CounterpartyAccount(bank, branch, number);
		if (name == null && document == null && personType == null && account == null) {
			return null;
		}
		return new ReportedCounterparty(name, document, personType == null ? null : PersonType.valueOf(personType),
				account);
	}

	private record Header(LocalDate date, String title, String note, boolean extraordinary,
			ClassificationSource source) {
	}
}
