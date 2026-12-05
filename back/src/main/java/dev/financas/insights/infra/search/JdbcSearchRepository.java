package dev.financas.insights.infra.search;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

import dev.financas.insights.application.search.SearchRepository;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * A busca sem período no SQL: o favorecido pela resolução gravada ({@code transaction_resolution}), a contrapartida
 * pelos lançamentos e a página por {@code LIMIT}/{@code OFFSET}.
 */
@Repository
public class JdbcSearchRepository implements SearchRepository {

	private final JdbcClient jdbc;

	public JdbcSearchRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Long> findIds(Scope scope, int offset, int limit) {
		Where where = where(scope);
		return where.params()
			.apply(jdbc.sql("SELECT t.id FROM ledger_transaction t WHERE " + where.sql()
					+ " ORDER BY t.date, t.id LIMIT :limit OFFSET :offset"))
			.param("limit", limit)
			.param("offset", offset)
			.query(Long.class)
			.list();
	}

	@Override
	public int count(Scope scope) {
		Where where = where(scope);
		return where.params()
			.apply(jdbc.sql("SELECT count(*) FROM ledger_transaction t WHERE " + where.sql()))
			.query(Integer.class)
			.single();
	}

	@Override
	public List<Counter> spendingCounters(Scope scope) {
		Where where = where(scope);
		// uma linha por conta e sinal, não por transação (#558): a soma em centavos inteiros é exata, e o sinal fica
		// fora dela porque a saída em "A classificar" só entra no gasto se positiva (Spending.counts)
		return where.params()
			.apply(jdbc.sql("""
					SELECT c.account_id, a.klass, a.type, a.system_code,
					    CASE WHEN c.amount LIKE '-%' THEN -1 ELSE 1 END AS sign,
					    SUM(CAST(ROUND(CAST(c.amount AS REAL) * 100) AS INTEGER)) AS cents
					FROM entry c JOIN account a ON a.id = c.account_id
					WHERE c.role = 'COUNTER' AND c.status <> 'REMOVED'
					    AND (a.klass = 'EXPENSE' OR a.system_code = 'SUSPENSE')
					    AND c.transaction_id IN (SELECT t.id FROM ledger_transaction t WHERE""" + " " + where.sql() + """
					)
					GROUP BY c.account_id, a.klass, a.type, a.system_code, sign"""))
			.query((rs, i) -> {
				String system = rs.getString("system_code");
				return new Counter(new AccountRef(rs.getLong("account_id"), AccountClass.valueOf(rs.getString("klass")),
						AccountType.valueOf(rs.getString("type")), system == null ? null : SystemAccount.valueOf(system)),
						BigDecimal.valueOf(rs.getLong("cents"), 2));
			})
			.list();
	}

	private record Where(String sql, UnaryOperator<StatementSpec> params) {
	}

	private static Where where(Scope scope) {
		List<String> conditions = new ArrayList<>();
				if (scope.payeeId() != null) {
			conditions.add("t.id IN (SELECT r.transaction_id FROM transaction_resolution r WHERE r.payee_id = :payee)");
		}
		if (scope.categoryId() != null) {
			// parte das contas (a categoria e as filhas, pelo índice de parent_id) para os lançamentos delas
			conditions.add("""
					t.id IN (SELECT c.transaction_id FROM entry c
					    WHERE c.account_id IN (SELECT a.id FROM account a WHERE a.id = :category OR a.parent_id = :category)
					    AND c.role = 'COUNTER' AND c.status <> 'REMOVED')""");
		}
		if (scope.pending() != null) {
			conditions.add((scope.pending() ? "" : "NOT ") + """
					EXISTS (SELECT 1 FROM entry s JOIN account a ON a.id = s.account_id
					    WHERE s.transaction_id = t.id AND a.system_code = 'SUSPENSE')""");
		}
		if (scope.extraordinary() != null) {
			conditions.add("t.extraordinary = :extraordinary");
		}
		UnaryOperator<StatementSpec> params = spec -> {
			StatementSpec with = spec;
			if (scope.payeeId() != null) {
				with = with.param("payee", scope.payeeId());
			}
			if (scope.categoryId() != null) {
				with = with.param("category", scope.categoryId());
			}
			if (scope.extraordinary() != null) {
				with = with.param("extraordinary", scope.extraordinary() ? 1 : 0);
			}
			return with;
		};
		// o caso de uso só chega aqui com o favorecido ou a contrapartida, que limitam pelo índice
		return new Where(conditions.isEmpty() ? "1 = 1" : String.join(" AND ", conditions), params);
	}
}
