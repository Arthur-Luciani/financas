package dev.financas.ledger.infra.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
			.query((rs, i) -> {
				long source = rs.getLong("source_record_id");
				Long sourceRecordId = rs.wasNull() ? null : source;
				return new BalanceAssertion(rs.getLong("account_id"), LocalDate.parse(rs.getString("date")),
						new BigDecimal(rs.getString("balance")), sourceRecordId);
			})
			.list();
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
