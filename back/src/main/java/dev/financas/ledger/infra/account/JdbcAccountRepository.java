package dev.financas.ledger.infra.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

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

	private final JdbcClient jdbc;

	private final JsonMapper json;

	/** Quantos ids por consulta, abaixo do teto de parâmetros do SQLite. */
	private static final int MAX_IDS = 400;

	public JdbcAccountRepository(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	@Override
	public List<Account> findAll() {
		return jdbc.sql(SELECT + " ORDER BY position, id").query((rs, i) -> map(rs)).list();
	}

	@Override
	public Optional<Account> findById(long id) {
		return jdbc.sql(SELECT + " WHERE id = :id").param("id", id).query((rs, i) -> map(rs)).optional();
	}

	@Override
	public List<Account> findNameCandidates(String name) {
		return jdbc.sql(SELECT + " WHERE length(name) = :length ORDER BY position, id")
			.param("length", name.codePointCount(0, name.length()))
			.query((rs, i) -> map(rs))
			.list();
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
	public List<Account> findTracked() {
		List<String> types = Arrays.stream(AccountType.values())
			.filter(AccountType::isTracked)
			.map(AccountType::name)
			.toList();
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
		return jdbc.sql(SELECT + " WHERE system_code = :code")
			.param("code", code.name())
			.query((rs, i) -> map(rs))
			.optional()
			.orElseThrow(() -> new NoSuchElementException("A conta de sistema \"" + code.label() + "\" não existe"));
	}

	@Override
	public List<Account> findSystemAccounts() {
		return jdbc.sql(SELECT + " WHERE system_code IS NOT NULL ORDER BY position, id").query((rs, i) -> map(rs)).list();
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
		List<Long> all = List.copyOf(ids);
		List<Account> found = new ArrayList<>();
		for (int from = 0; from < all.size(); from += MAX_IDS) {
			found.addAll(jdbc.sql(SELECT + " WHERE id IN (:ids) ORDER BY position, id")
				.param("ids", all.subList(from, Math.min(all.size(), from + MAX_IDS)))
				.query((rs, i) -> map(rs))
				.list());
		}
		return found;
	}

	@Override
	public Account save(Account account) {
		if (account.id() != null && exists(account.id())) {
			jdbc.sql("""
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
				.update();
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
		jdbc.sql("DELETE FROM account WHERE id = :id").param("id", id).update();
	}

	private boolean exists(long id) {
		return jdbc.sql("SELECT count(*) FROM account WHERE id = :id").param("id", id).query(Integer.class).single() > 0;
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
