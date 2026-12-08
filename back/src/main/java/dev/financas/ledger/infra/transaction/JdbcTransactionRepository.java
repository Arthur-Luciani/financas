package dev.financas.ledger.infra.transaction;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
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
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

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
 */
@Repository
public class JdbcTransactionRepository implements TransactionRepository {

	private static final String ENTRY_COLUMNS = """
			SELECT e.*, a.klass, a.type, a.system_code
			FROM entry e JOIN account a ON a.id = e.account_id""";

	private static final String ENTRY_ORDER = " ORDER BY CASE e.role WHEN 'FACT' THEN 0 ELSE 1 END, e.id";

	private final JdbcClient jdbc;

	public JdbcTransactionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Transaction> findById(long id) {
		return load("t.id = :id", spec -> spec.param("id", id)).stream().findFirst();
	}

	@Override
	public Optional<Transaction> findByEntryId(long entryId) {
		return load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.id = :entry)",
				spec -> spec.param("entry", entryId))
			.stream()
			.findFirst();
	}

	/** Numa consulta por pedaço de ids (o desfazer e a sincronização, #565). */
	@Override
	public List<Transaction> findByEntryIds(Collection<Long> entryIds) {
		List<Long> distinct = entryIds.stream().distinct().toList();
		List<Transaction> found = new ArrayList<>();
		for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY));
			found.addAll(load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.id IN (:ids))",
					spec -> spec.param("ids", chunk)));
		}
		// a transação com lançamentos em dois pedaços vem uma vez só
		Set<Long> seen = new HashSet<>();
		return found.stream().filter(tx -> seen.add(tx.id())).toList();
	}

	@Override
	public List<Transaction> findByPeriod(LocalDate from, LocalDate to, Long accountId) {
		String where = "t.date BETWEEN :from AND :to";
		if (accountId != null) {
			where += " AND t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)";
		}
		return load(where, spec -> {
			StatementSpec with = spec.param("from", from.toString()).param("to", to.toString());
			return accountId == null ? with : with.param("account", accountId);
		});
	}

	/** Quantos ids por consulta: o {@code IN (…)} não passa do teto de parâmetros do SQLite. */
	static final int IDS_PER_QUERY = 400;

	@Override
	public List<Transaction> findByIds(Collection<Long> ids) {
		List<Long> distinct = ids.stream().distinct().toList();
		List<Transaction> found = new ArrayList<>();
		for (int from = 0; from < distinct.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = distinct.subList(from, Math.min(distinct.size(), from + IDS_PER_QUERY));
			found.addAll(load("t.id IN (:ids)", spec -> spec.param("ids", chunk)));
		}
		found.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::id));
		return found;
	}

	@Override
	public List<Transaction> findAll() {
		return load("1 = 1", spec -> spec);
	}

	@Override
	public List<Transaction> findBatch(long afterId, int limit) {
		return byId(load("t.id IN (SELECT b.id FROM ledger_transaction b WHERE b.id > :after ORDER BY b.id LIMIT :limit)",
				spec -> spec.param("after", afterId).param("limit", limit)));
	}

	@Override
	public List<Transaction> findPendingBatch(long afterId, int limit) {
		// parte da conta "A classificar" (cadastro) para os lançamentos dela, pelo índice da conta
		return byId(load("""
				t.id IN (SELECT DISTINCT x.transaction_id FROM account a CROSS JOIN entry x ON x.account_id = a.id
				    WHERE a.system_code = :suspense AND x.transaction_id > :after
				    ORDER BY x.transaction_id LIMIT :limit)""",
				spec -> spec.param("suspense", SystemAccount.SUSPENSE.name())
					.param("after", afterId)
					.param("limit", limit)));
	}

	@Override
	public List<Transaction> findByFact(long accountId, BigDecimal amount, LocalDate upTo) {
		// o valor em centavos pelo índice parcial da V24; o sinal e o resto o domínio confere
		return load("""
				t.id IN (SELECT e.transaction_id FROM entry e WHERE e.role = 'FACT'
				    AND CAST(round(abs(e.amount) * 100) AS INTEGER) = :cents AND e.posted_on <= :upTo
				    AND e.account_id = :account)""",
				spec -> spec.param("cents", amount.abs().movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact())
					.param("upTo", upTo.toString())
					.param("account", accountId))
			.stream()
			.filter(tx -> tx.facts()
				.stream()
				.anyMatch(fact -> fact.account().id() == accountId && fact.amount().compareTo(amount) == 0))
			.toList();
	}

	private static List<Transaction> byId(List<Transaction> txs) {
		return txs.stream().sorted(Comparator.comparing(Transaction::id)).toList();
	}

	@Override
	public List<Transaction> findByAccount(long accountId) {
		return load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)",
				spec -> spec.param("account", accountId));
	}

	/**
	 * Em duas passadas: primeiro grava cada transação e os seus lançamentos (o fato que veio de
	 * outra muda de {@code transaction_id}); depois apaga, em cada uma, as contrapartidas que saíram,
	 * e por fim as transações apagadas com o que sobrou nelas. Entre as passadas uma transação pode
	 * não fechar; por isso nada é lido no meio. Cada leitura é uma consulta só para a gravação inteira (#565): o dono
	 * dos lançamentos antes, os lançamentos das transações gravadas depois, e a releitura do que foi gravado no fim.
	 */
	@Override
	public List<Transaction> saveAll(List<Transaction> transactions, Collection<Long> deletedIds) {
		Set<Long> involved = new HashSet<>(deletedIds);
		transactions.stream().map(Transaction::id).filter(Objects::nonNull).forEach(involved::add);
		requireNoEntryFromOutside(transactions, involved);
		Map<Long, Set<Long>> kept = new LinkedHashMap<>();
		for (Transaction tx : transactions) {
			long id = saveHeader(tx);
			Set<Long> entryIds = new HashSet<>();
			for (Entry entry : tx.entries()) {
				entryIds.add(saveEntry(id, entry));
			}
			kept.put(id, entryIds);
		}
		removeEntriesThatLeft(kept);
		List<Long> deleted = deletedIds.stream().distinct().toList();
		for (int from = 0; from < deleted.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = deleted.subList(from, Math.min(deleted.size(), from + IDS_PER_QUERY));
			jdbc.sql("DELETE FROM entry WHERE transaction_id IN (:ids)").param("ids", chunk).update();
			jdbc.sql("DELETE FROM ledger_transaction WHERE id IN (:ids)").param("ids", chunk).update();
		}
		// relidas numa consulta só, na ordem em que vieram
		Map<Long, Transaction> saved = new HashMap<>();
		findByIds(kept.keySet()).forEach(tx -> saved.put(tx.id(), tx));
		return kept.keySet().stream().map(id -> Objects.requireNonNull(saved.get(id), "transação gravada")).toList();
	}

	/** O lançamento que já está gravado em outra transação só muda se ela também está nesta gravação. */
	private void requireNoEntryFromOutside(List<Transaction> transactions, Set<Long> involved) {
		Map<Long, Transaction> byEntry = new LinkedHashMap<>();
		for (Transaction tx : transactions) {
			tx.entries().stream().map(Entry::id).filter(Objects::nonNull).forEach(entryId -> byEntry.put(entryId, tx));
		}
		Map<Long, Long> owners = new HashMap<>();
		List<Long> entryIds = List.copyOf(byEntry.keySet());
		for (int from = 0; from < entryIds.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = entryIds.subList(from, Math.min(entryIds.size(), from + IDS_PER_QUERY));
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

	/** Apaga as contrapartidas que saíram de cada transação; um fato nunca sai sem ir para outra. */
	private void removeEntriesThatLeft(Map<Long, Set<Long>> kept) {
		List<Long> left = new ArrayList<>();
		List<Long> transactionIds = List.copyOf(kept.keySet());
		for (int from = 0; from < transactionIds.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = transactionIds.subList(from, Math.min(transactionIds.size(), from + IDS_PER_QUERY));
			jdbc.sql("SELECT id, transaction_id, role FROM entry WHERE transaction_id IN (:ids)")
				.param("ids", chunk)
				.query((rs, i) -> {
					long id = rs.getLong("id");
					long transactionId = rs.getLong("transaction_id");
					if (kept.get(transactionId).contains(id)) {
						return id;
					}
					if (EntryRole.valueOf(rs.getString("role")) == EntryRole.FACT) {
						throw new IllegalStateException("O lançamento de fato " + id + " sairia da transação "
								+ transactionId + " sem ir para outra: fatos não se apagam");
					}
					left.add(id);
					return id;
				})
				.list();
		}
		for (int from = 0; from < left.size(); from += IDS_PER_QUERY) {
			jdbc.sql("DELETE FROM entry WHERE id IN (:ids)")
				.param("ids", left.subList(from, Math.min(left.size(), from + IDS_PER_QUERY)))
				.update();
		}
	}

	@Override
	public List<Transaction> findOpeningCandidates(long accountId) {
		return load("t.id IN (SELECT x.transaction_id FROM entry x WHERE x.account_id = :account)"
				+ " AND t.id IN (SELECT y.transaction_id FROM entry y JOIN account s ON s.id = y.account_id"
				+ " WHERE s.system_code = 'OPENING_BALANCE')", spec -> spec.param("account", accountId));
	}

	@Override
	public Optional<LocalDate> firstPostedOnExcept(long accountId, Collection<Long> excluded) {
		if (excluded.isEmpty()) {
			return firstPostedOn(accountId);
		}
		return jdbc.sql("SELECT min(posted_on) FROM entry WHERE account_id = :account AND status <> 'REMOVED'"
				+ " AND transaction_id NOT IN (:excluded)")
			.param("account", accountId)
			.param("excluded", excluded)
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single();
	}

	@Override
	public List<Transaction> findOpeningBalances(long accountId) {
		return load("t.opening_balance_of = :account", spec -> spec.param("account", accountId));
	}

	@Override
	public boolean isOpeningBalance(long id) {
		return jdbc.sql("SELECT count(*) FROM ledger_transaction WHERE id = :id AND opening_balance_of IS NOT NULL")
			.param("id", id)
			.query(Integer.class)
			.single() > 0;
	}

	@Override
	public Transaction saveOpeningBalance(long accountId, Transaction opening) {
		Transaction saved = save(opening);
		markOpeningBalance(saved.id(), accountId);
		return saved;
	}

	/** Marca a transação gravada como o saldo de abertura da conta (o desfazer a recria sem a marca). */
	public void markOpeningBalance(long id, long accountId) {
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
		String statuses = mode == BalanceMode.WITH_PENDING ? "('POSTED', 'PENDING')" : "('POSTED')";
		Map<LocalDate, BigDecimal> found = new LinkedHashMap<>();
		List<LocalDate> distinct = dates.stream().distinct().toList();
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
		return jdbc.sql("SELECT min(posted_on) FROM entry WHERE account_id = :account AND status <> 'REMOVED'")
			.param("account", accountId)
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single();
	}

	@Override
	public Optional<LocalDate> lastPostedOn(long accountId, LocalDate upTo) {
		return jdbc.sql("SELECT max(posted_on) FROM entry WHERE account_id = :account AND posted_on <= :upTo")
			.param("account", accountId)
			.param("upTo", upTo.toString())
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single();
	}

	@Override
	public boolean hasEntries(long accountId) {
		return jdbc.sql("SELECT count(*) FROM entry WHERE account_id = :account")
			.param("account", accountId)
			.query(Integer.class)
			.single() > 0;
	}

	/** As contas dadas que têm algum lançamento, numa consulta por pedaço de ids (o desfazer, #565). */
	public Set<Long> accountsWithEntries(Collection<Long> accountIds) {
		List<Long> all = accountIds.stream().distinct().toList();
		Set<Long> found = new HashSet<>();
		for (int from = 0; from < all.size(); from += IDS_PER_QUERY) {
			found.addAll(jdbc.sql("SELECT DISTINCT account_id FROM entry WHERE account_id IN (:ids)")
				.param("ids", all.subList(from, Math.min(all.size(), from + IDS_PER_QUERY)))
				.query(Long.class)
				.list());
		}
		return found;
	}

	@Override
	public boolean hasEntriesAfter(long accountId, LocalDate date) {
		return jdbc.sql("SELECT count(*) FROM entry WHERE account_id = :account AND posted_on > :date"
				+ " AND status <> 'REMOVED'")
			.param("account", accountId)
			.param("date", date.toString())
			.query(Integer.class)
			.single() > 0;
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

	/** As transações que satisfazem {@code where} (sobre {@code ledger_transaction t}), por data e id. */
	private List<Transaction> load(String where, UnaryOperator<StatementSpec> params) {
		Map<Long, Header> headers = new LinkedHashMap<>();
		params.apply(jdbc.sql("SELECT t.* FROM ledger_transaction t WHERE " + where + " ORDER BY t.date, t.id"))
			.query((rs, i) -> headers.put(rs.getLong("id"), header(rs)))
			.list();
		if (headers.isEmpty()) {
			return List.of();
		}
		// os lançamentos pelos ids já achados (o índice do lançamento), em pedaços: refazer o filtro sobre a tabela das
		// transações varreria a tabela inteira (sensor do plano, #558)
		Map<Long, List<Entry>> entries = new LinkedHashMap<>();
		List<Long> ids = List.copyOf(headers.keySet());
		for (int from = 0; from < ids.size(); from += IDS_PER_QUERY) {
			List<Long> chunk = ids.subList(from, Math.min(ids.size(), from + IDS_PER_QUERY));
			jdbc.sql(ENTRY_COLUMNS + " WHERE e.transaction_id IN (:ids)" + ENTRY_ORDER)
				.param("ids", chunk)
				.query((rs, i) -> entries.computeIfAbsent(rs.getLong("transaction_id"), k -> new ArrayList<>())
					.add(entry(rs)))
				.list();
		}
		List<Transaction> result = new ArrayList<>();
		headers.forEach((id, h) -> result.add(new Transaction(id, h.date(), entries.getOrDefault(id, List.of()),
				h.title(), h.note(), h.extraordinary(), h.source())));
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
		return new Entry(rs.getLong("id"), account, new BigDecimal(rs.getString("amount")),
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
