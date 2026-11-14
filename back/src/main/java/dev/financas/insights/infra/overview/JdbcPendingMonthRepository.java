package dev.financas.insights.infra.overview;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.insights.application.overview.PendingMonthRepository;
import dev.financas.insights.domain.overview.PendingMonth;

/**
 * Os meses com pendente no SQL. Parte de "A classificar" (cadastro) para as contrapartidas nela, pelo índice de
 * {@code entry (account_id, …)}, sem varrer {@code entry} nem {@code ledger_transaction}; a saída é somada em
 * centavos inteiros (exata), por transação e depois por mês.
 */
@Repository
public class JdbcPendingMonthRepository implements PendingMonthRepository {

	private final JdbcClient jdbc;

	public JdbcPendingMonthRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<PendingMonth> pendingMonths(Collection<Long> accountIds) {
		if (accountIds.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				SELECT p.month, count(*) AS n, sum(p.cents) AS cents FROM (
				    SELECT substr(t.date, 1, 7) AS month,
				        sum(CASE WHEN CAST(round(c.amount * 100) AS INTEGER) > 0
				            THEN CAST(round(c.amount * 100) AS INTEGER) ELSE 0 END) AS cents
				    FROM account s
				    CROSS JOIN entry c ON c.account_id = s.id AND c.role = 'COUNTER' AND c.status <> 'REMOVED'
				    CROSS JOIN ledger_transaction t ON t.id = c.transaction_id
				    WHERE s.system_code = 'SUSPENSE'
				        AND EXISTS (SELECT 1 FROM entry x WHERE x.transaction_id = t.id AND x.account_id IN (:accounts))
				    GROUP BY t.id
				) p
				GROUP BY p.month ORDER BY p.month""")
			.param("accounts", List.copyOf(accountIds))
			.query((rs, i) -> new PendingMonth(YearMonth.parse(rs.getString("month")), rs.getInt("n"),
					BigDecimal.valueOf(rs.getLong("cents"), 2)))
			.list();
	}
}
