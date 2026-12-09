package dev.financas.ledger.infra.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.history.application.TransactionReads;
import dev.financas.ledger.application.account.AccountFilter;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountDetails;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.SystemAccount;

/** As contas do Livro com {@link JdbcClient}; os detalhes por tipo vão em JSON. */
@Repository
public class JdbcAccountRepository implements AccountRepository {

	private static final String SELECT = """
			SELECT id, name, klass, type, parent_id, position, archived, system_code, opened_on, closed_on, details
			FROM account""";

	/** As categorias ativas de uma classe, cada uma com o lugar entre as irmãs (as de topo são irmãs entre si). */
	private static final String ACTIVE_TREE = """
			WITH act AS (
			  SELECT id, name, klass, type, parent_id, position, archived, system_code, opened_on, closed_on, details,
			         ROW_NUMBER() OVER (PARTITION BY parent_id ORDER BY position, id) - 1 AS rnk,
			         COUNT(*) OVER (PARTITION BY parent_id) AS sib
			  FROM account
			  WHERE type = 'CATEGORY' AND klass = :klass AND archived = 0)
			""";

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final TransactionReads reads;

	/** O tipo das contas no {@link TransactionReads}: toda gravação de conta passa por {@link #save} ou {@link #delete}. */
	private static final String KIND = "account";

	/** Quantos ids por consulta, abaixo do teto de parâmetros do SQLite. */
	private static final int MAX_IDS = 400;

	/** Sem transação do Spring (os testes de repositório): toda leitura vai ao banco. */
	public JdbcAccountRepository(JdbcClient jdbc, JsonMapper json) {
		this(jdbc, json, TransactionReads.NONE);
	}

	@Autowired
	public JdbcAccountRepository(JdbcClient jdbc, JsonMapper json, TransactionReads reads) {
		this.jdbc = jdbc;
		this.json = json;
		this.reads = reads;
	}

	@Override
	public List<Account> findAll() {
		return jdbc.sql(SELECT + " ORDER BY position, id").query((rs, i) -> map(rs)).list();
	}

	@Override
	public List<Account> findPage(AccountFilter filter, int offset, int limit) {
		StringBuilder where = new StringBuilder(" WHERE 1 = 1");
		Map<String, Object> params = new HashMap<>();
		if (filter.klass() != null) {
			where.append(" AND klass = :klass");
			params.put("klass", filter.klass().name());
		}
		if (filter.type() != null) {
			where.append(" AND type = :type");
			params.put("type", filter.type().name());
		}
		if (!filter.includeArchived()) {
			where.append(" AND archived = 0");
		}
		if (filter.ids() != null) {
			where.append(" AND id IN (:ids)");
			params.put("ids", filter.ids().isEmpty() ? List.of(-1L) : filter.ids());
		}
		if (filter.parentIds() != null) {
			where.append(" AND parent_id IN (:parents)");
			params.put("parents", filter.parentIds().isEmpty() ? List.of(-1L) : filter.parentIds());
		}
		if (filter.topLevel() != null) {
			where.append(filter.topLevel() ? " AND parent_id IS NULL" : " AND parent_id IS NOT NULL");
		}
		if (filter.tracked()) {
			where.append(" AND system_code IS NULL AND type IN (:trackedTypes)");
			params.put("trackedTypes", Arrays.stream(AccountType.values())
				.filter(AccountType::isTracked)
				.map(AccountType::name)
				.toList());
		}
		if (filter.openChoices()) {
			where.append(" AND closed_on IS NULL AND klass IN ('ASSET', 'LIABILITY')"
					+ " AND NOT (type = 'RECEIVABLE' AND parent_id IS NULL)");
		}
		if (filter.open()) {
			where.append(" AND closed_on IS NULL");
		}
		JdbcClient.StatementSpec sql = jdbc.sql(SELECT + where + " ORDER BY position, id LIMIT :limit OFFSET :offset");
		params.forEach(sql::param);
		return sql.param("limit", limit).param("offset", offset).query((rs, i) -> map(rs)).list();
	}

	@Override
	public List<Account> findWithParents(Collection<Long> ids) {
		List<Account> found = findByIds(ids);
		List<Long> parents = found.stream()
			.map(Account::parentId)
			.filter(parent -> parent != null && !ids.contains(parent))
			.distinct()
			.toList();
		if (parents.isEmpty()) {
			return found;
		}
		List<Account> all = new ArrayList<>(found);
		all.addAll(findByIds(parents));
		return all;
	}

	@Override
	public Map<Long, Integer> countActiveChildren(Collection<Long> parentIds) {
		Map<Long, Integer> counts = new HashMap<>();
		List<Long> all = List.copyOf(parentIds);
		for (int from = 0; from < all.size(); from += MAX_IDS) {
			jdbc.sql("""
					SELECT parent_id, count(*) FROM account
					WHERE parent_id IN (:ids) AND archived = 0 AND closed_on IS NULL AND type = 'CATEGORY'
					GROUP BY parent_id""")
				.param("ids", all.subList(from, Math.min(all.size(), from + MAX_IDS)))
				.query((rs, i) -> {
					counts.put(rs.getLong(1), rs.getInt(2));
					return null;
				})
				.list();
		}
		return counts;
	}

	@Override
	public List<TreeRow> findActiveTree(AccountClass klass, int offset, int limit) {
		return jdbc.sql(ACTIVE_TREE + """
				SELECT c.id, c.name, c.klass, c.type, c.parent_id, c.position, c.archived, c.system_code, c.opened_on,
				       c.closed_on, c.details, c.rnk, c.sib
				FROM act c LEFT JOIN act p ON p.id = c.parent_id
				ORDER BY COALESCE(p.position, c.position), COALESCE(p.id, c.id), (c.parent_id IS NOT NULL),
				         c.position, c.id
				LIMIT :limit OFFSET :offset""")
			.param("klass", klass.name())
			.param("limit", limit)
			.param("offset", offset)
			.query((rs, i) -> new TreeRow(map(rs), rs.getInt("rnk"), rs.getInt("sib")))
			.list();
	}

	@Override
	public int countActiveTree(AccountClass klass) {
		return jdbc.sql("SELECT count(*) FROM account WHERE type = 'CATEGORY' AND klass = :klass AND archived = 0")
			.param("klass", klass.name())
			.query(Integer.class)
			.single();
	}

	@Override
	public List<Account> findArchivedCategories(AccountClass klass, int offset, int limit) {
		return jdbc.sql(SELECT + " WHERE type = 'CATEGORY' AND klass = :klass AND archived = 1"
				+ " ORDER BY position, id LIMIT :limit OFFSET :offset")
			.param("klass", klass.name())
			.param("limit", limit)
			.param("offset", offset)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public int countArchivedCategories(AccountClass klass) {
		return jdbc.sql("SELECT count(*) FROM account WHERE type = 'CATEGORY' AND klass = :klass AND archived = 1")
			.param("klass", klass.name())
			.query(Integer.class)
			.single();
	}

	@Override
	public Optional<Account> findById(long id) {
		return Optional.ofNullable(byIds(List.of(new ById(id))).get(new ById(id)));
	}

	@Override
	public List<Account> findNameCandidates(String name) {
		return jdbc.sql(SELECT + " WHERE length(name) = :length ORDER BY position, id")
			.param("length", name.codePointCount(0, name.length()))
			.query((rs, i) -> map(rs))
			.list();
	}

	/** O desfazer e a conta nova da sincronização (#565). */
	@Override
	public List<Account> findNameCandidates(Collection<String> names) {
		List<Integer> lengths = names.stream().map(name -> name.codePointCount(0, name.length())).distinct().toList();
		return jdbc.sql(SELECT + " WHERE length(name) IN (:lengths) ORDER BY position, id")
			.param("lengths", lengths)
			.query((rs, i) -> map(rs))
			.list();
	}

	/** Os ids das filhas de cada conta dada que tem alguma, numa consulta por pedaço (o desfazer, #565). */
	public Map<Long, Set<Long>> childrenOf(Collection<Long> parentIds) {
		List<Long> all = List.copyOf(parentIds);
		Map<Long, Set<Long>> children = new HashMap<>();
		for (int from = 0; from < all.size(); from += MAX_IDS) {
			jdbc.sql("SELECT id, parent_id FROM account WHERE parent_id IN (:ids)")
				.param("ids", all.subList(from, Math.min(all.size(), from + MAX_IDS)))
				.query((rs, i) -> children.computeIfAbsent(rs.getLong("parent_id"), id -> new HashSet<>())
					.add(rs.getLong("id")))
				.list();
		}
		return children;
	}

	@Override
	public List<Account> findChildren(long parentId) {
		return jdbc.sql(SELECT + " WHERE parent_id = :parent ORDER BY position, id")
			.param("parent", parentId)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public boolean hasChildren(long id) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM account WHERE parent_id = :id)")
			.param("id", id)
			.query(Integer.class)
			.single() == 1;
	}

	@Override
	public List<Account> findSiblings(Long parentId, AccountClass klass) {
		return jdbc.sql(SELECT + " WHERE parent_id IS :parent AND klass = :klass ORDER BY position, id")
			.param("parent", parentId)
			.param("klass", klass.name())
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public int nextPosition(Long parentId) {
		return jdbc.sql("SELECT coalesce(max(position), -1) + 1 FROM account WHERE parent_id IS :parent")
			.param("parent", parentId)
			.query(Integer.class)
			.single();
	}

	@Override
	public Optional<Account> findTopLevelOfType(AccountType type) {
		return jdbc.sql(SELECT + " WHERE type = :type AND parent_id IS NULL ORDER BY position, id LIMIT 1")
			.param("type", type.name())
			.query((rs, i) -> map(rs))
			.optional();
	}

	@Override
	public List<Account> findByTypes(Collection<AccountType> wanted) {
		if (wanted.isEmpty()) {
			return List.of();
		}
		List<String> types = wanted.stream().map(AccountType::name).toList();
		return jdbc.sql(SELECT + " WHERE system_code IS NULL AND type IN (:types) ORDER BY position, id")
			.param("types", types)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public List<Account> findChildrenOfType(AccountType type) {
		return jdbc.sql(SELECT + " WHERE type = :type AND parent_id IS NOT NULL ORDER BY position, id")
			.param("type", type.name())
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public Account findSystem(SystemAccount code) {
		return systemAccounts().stream()
			.filter(account -> account.system() == code)
			.findFirst()
			.orElseThrow(() -> new NoSuchElementException("A conta de sistema \"" + code.label() + "\" não existe"));
	}

	@Override
	public List<Account> findSystemAccounts(Collection<SystemAccount> codes) {
		if (codes.isEmpty()) {
			return List.of();
		}
		return systemAccounts().stream().filter(account -> codes.contains(account.system())).toList();
	}

	/**
	 * Todas as contas de sistema (poucas, uma por {@link SystemAccount}), lidas uma vez por transação do banco
	 * (ADR-0053): o fechamento da alteração, o classificador e os casos de uso pedem cada uma por conta própria.
	 */
	private List<Account> systemAccounts() {
		return reads.read(KIND, "system", () -> List.copyOf(jdbc
			.sql(SELECT + " WHERE system_code IN (:codes) ORDER BY position, id")
			.param("codes", Arrays.stream(SystemAccount.values()).map(SystemAccount::name).toList())
			.query((rs, i) -> map(rs))
			.list()));
	}

	@Override
	public List<Account> findBatch(long afterId, int limit) {
		return jdbc.sql(SELECT + " WHERE id > :after ORDER BY id LIMIT :limit")
			.param("after", afterId)
			.param("limit", limit)
			.query((rs, i) -> map(rs))
			.list();
	}

	@Override
	public List<Account> findByIds(Collection<Long> ids) {
		List<Account> found = new ArrayList<>(byIds(ids.stream().map(ById::new).toList()).values());
		found.sort(Comparator.comparingInt(Account::position).thenComparing(Account::id));
		return found;
	}

	/** Uma conta pelo id, no {@link TransactionReads}. */
	private record ById(long id) {
	}

	/**
	 * As contas pelo id, as que a transação do banco ainda não leu numa consulta por pedaço (ADR-0053): o caso de uso,
	 * o "antes" do histórico, o classificador e a abertura não releem a mesma conta.
	 */
	private Map<ById, Account> byIds(Collection<ById> ids) {
		return reads.readAll(KIND, ids, keys -> {
			List<Long> all = keys.stream().map(ById::id).toList();
			Map<ById, Account> found = new HashMap<>();
			for (int from = 0; from < all.size(); from += MAX_IDS) {
				jdbc.sql(SELECT + " WHERE id IN (:ids)")
					.param("ids", all.subList(from, Math.min(all.size(), from + MAX_IDS)))
					.query((rs, i) -> map(rs))
					.list()
					.forEach(account -> found.put(new ById(account.id()), account));
			}
			return found;
		});
	}

	@Override
	public Account save(Account account) {
		reads.wrote(KIND);
		// com id, o UPDATE primeiro: sem uma leitura para saber se a conta existe (#565)
		if (account.id() != null && jdbc.sql("""
					UPDATE account SET name = :name, position = :position, archived = :archived,
					    opened_on = :openedOn, closed_on = :closedOn, details = :details
					WHERE id = :id""")
				.param("id", account.id())
				.param("name", account.name())
				.param("position", account.position())
				.param("archived", account.archived() ? 1 : 0)
				.param("openedOn", text(account.openedOn()))
				.param("closedOn", text(account.closedOn()))
				.param("details", detailsJson(account.details()))
				.update() > 0) {
			return findById(account.id()).orElseThrow();
		}
		KeyHolder key = new GeneratedKeyHolder();
		jdbc.sql("""
				INSERT INTO account (id, name, klass, type, parent_id, position, archived, system_code, opened_on,
				    closed_on, details)
				VALUES (:id, :name, :klass, :type, :parentId, :position, :archived, :system, :openedOn, :closedOn,
				    :details)""")
			.param("id", account.id())
			.param("name", account.name())
			.param("klass", account.klass().name())
			.param("type", account.type().name())
			.param("parentId", account.parentId())
			.param("position", account.position())
			.param("archived", account.archived() ? 1 : 0)
			.param("system", account.system() == null ? null : account.system().name())
			.param("openedOn", text(account.openedOn()))
			.param("closedOn", text(account.closedOn()))
			.param("details", detailsJson(account.details()))
			.update(key);
		long id = account.id() != null ? account.id() : key.getKey().longValue();
		return findById(id).orElseThrow();
	}

	@Override
	public void delete(long id) {
		reads.wrote(KIND);
		jdbc.sql("DELETE FROM account WHERE id = :id").param("id", id).update();
	}

	private Account map(ResultSet rs) throws SQLException {
		long parent = rs.getLong("parent_id");
		Long parentId = rs.wasNull() ? null : parent;
		String system = rs.getString("system_code");
		return new Account(rs.getLong("id"), rs.getString("name"), AccountClass.valueOf(rs.getString("klass")),
				AccountType.valueOf(rs.getString("type")), parentId, rs.getInt("position"), rs.getInt("archived") == 1,
				system == null ? null : SystemAccount.valueOf(system), date(rs.getString("opened_on")),
				date(rs.getString("closed_on")), details(rs.getString("details")));
	}

	private String detailsJson(AccountDetails details) {
		return switch (details) {
			case null -> null;
			case BankDetails bank -> json.writeValueAsString(new BankDetailsJson(bank.institution(), bank.identification()));
		};
	}

	private AccountDetails details(String text) {
		if (text == null) {
			return null;
		}
		BankDetailsJson bank = json.readValue(text, BankDetailsJson.class);
		return new BankDetails(bank.institution(), bank.identification());
	}

	private static String text(LocalDate date) {
		return date == null ? null : date.toString();
	}

	private static LocalDate date(String text) {
		return text == null ? null : LocalDate.parse(text);
	}

	/** Os detalhes de uma conta bancária como ficam gravados. */
	record BankDetailsJson(String institution, String identification) {
	}
}
