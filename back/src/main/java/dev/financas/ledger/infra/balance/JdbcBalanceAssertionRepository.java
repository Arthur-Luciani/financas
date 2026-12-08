package dev.financas.ledger.infra.balance;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.ledger.application.balance.BalanceAssertionRepository;
import dev.financas.ledger.domain.balance.BalanceAssertion;

/** As âncoras de saldo com {@link JdbcClient}. */
@Repository
public class JdbcBalanceAssertionRepository implements BalanceAssertionRepository {

	private final JdbcClient jdbc;

	public JdbcBalanceAssertionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<BalanceAssertion> findByAccount(long accountId) {
		return jdbc.sql("""
				SELECT account_id, date, balance, source_record_id FROM balance_assertion
				WHERE account_id = :account ORDER BY date""")
			.param("account", accountId)
			.query((rs, i) -> assertion(rs))
			.list();
	}

	@Override
	public Map<Long, List<BalanceAssertion>> findByAccounts(Collection<Long> accountIds) {
		Map<Long, List<BalanceAssertion>> byAccount = new LinkedHashMap<>();
		if (accountIds.isEmpty()) {
			return byAccount;
		}
		jdbc.sql("""
				SELECT account_id, date, balance, source_record_id FROM balance_assertion
				WHERE account_id IN (:accounts) ORDER BY account_id, date""")
			.param("accounts", List.copyOf(accountIds))
			.query((rs, i) -> assertion(rs))
			.list()
			.forEach(anchor -> byAccount.computeIfAbsent(anchor.accountId(), id -> new ArrayList<>()).add(anchor));
		return byAccount;
	}

	private static BalanceAssertion assertion(ResultSet rs) throws SQLException {
		long source = rs.getLong("source_record_id");
		Long sourceRecordId = rs.wasNull() ? null : source;
		return new BalanceAssertion(rs.getLong("account_id"), LocalDate.parse(rs.getString("date")),
				new BigDecimal(rs.getString("balance")), sourceRecordId);
	}

	@Override
	public void save(BalanceAssertion assertion) {
		jdbc.sql("""
				INSERT INTO balance_assertion (account_id, date, balance, source_record_id)
				VALUES (:account, :date, :balance, :source)
				ON CONFLICT (account_id, date) DO UPDATE SET balance = excluded.balance,
				    source_record_id = excluded.source_record_id""")
			.param("account", assertion.accountId())
			.param("date", assertion.date().toString())
			.param("balance", assertion.balance().toPlainString())
			.param("source", assertion.sourceRecordId())
			.update();
	}
}
