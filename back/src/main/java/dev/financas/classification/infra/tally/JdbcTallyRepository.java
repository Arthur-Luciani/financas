package dev.financas.classification.infra.tally;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.tally.CounterpartyTally;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Os agregados do histórico no SQL. As consultas partem das contas (cadastro) para os lançamentos delas, pelo índice
 * de {@code entry (account_id, …)}, e dali para a transação e os outros lançamentos pelos índices de
 * {@code transaction_id}: nenhuma varre {@code entry} nem {@code ledger_transaction} (o {@code CROSS JOIN} fixa a
 * ordem no SQLite).
 */
@Repository
public class JdbcTallyRepository implements TallyRepository {

	/** As colunas da contraparte informada no fato {@code f}, na ordem do {@code GROUP BY}. */
	public static final String COUNTERPARTY = "f.counterparty_name, f.counterparty_document, f.counterparty_person_type,"
			+ " f.counterparty_bank, f.counterparty_branch, f.counterparty_account_number";

	/** A chave de ordem de uma transação: a data e o id, como o Livro as lê ({@code ORDER BY t.date, t.id}). */
	public static final String ORDER_KEY = "t.date || ' ' || printf('%019d', t.id)";

	private final JdbcClient jdbc;

	public JdbcTallyRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<CategoryGuesses.Tally> classified() {
		return jdbc.sql("""
				SELECT %s,
				    CASE WHEN CAST(f.amount AS REAL) < 0 THEN 'OUT' ELSE 'IN' END AS direction,
				    c.account_id, count(*) AS n, max(t.date) AS latest, min(%s) AS first
				FROM account a
				CROSS JOIN entry c ON c.account_id = a.id AND c.role = 'COUNTER'
				CROSS JOIN ledger_transaction t ON t.id = c.transaction_id
				CROSS JOIN entry f ON f.transaction_id = t.id AND f.role = 'FACT'
				WHERE (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'COUNTER') = 1
				    AND (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT') = 1
				    AND NOT EXISTS (SELECT 1 FROM entry x JOIN account s ON s.id = x.account_id
				        WHERE x.transaction_id = t.id AND s.system_code = 'SUSPENSE')
				GROUP BY 1, 2, 3, 4, 5, 6, 7, 8
				ORDER BY first""".formatted(COUNTERPARTY, ORDER_KEY))
			.query((rs, i) -> new CategoryGuesses.Tally(counterparty(rs), Direction.valueOf(rs.getString("direction")),
					rs.getLong("account_id"), rs.getInt("n"), LocalDate.parse(rs.getString("latest"))))
			.list();
	}

	@Override
	public List<CounterpartyTally> byCounterparty() {
		// a soma é em centavos inteiros (exata): o sum() do SQLite sobre TEXT passaria por REAL; round(valor * 100)
		// devolve o centavo exato de um valor com duas casas
		String perTransaction = """
				SELECT %s,
				    CASE WHEN (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT') = 1
				        THEN f.account_id END AS fact_account,
				    (SELECT sum(CAST(round(x.amount * 100) AS INTEGER)) FROM entry x
				        WHERE x.transaction_id = t.id AND x.role = 'FACT') AS cents,
				    EXISTS (SELECT 1 FROM entry x JOIN account s ON s.id = x.account_id
				        WHERE x.transaction_id = t.id AND s.system_code = 'SUSPENSE') AS pending,
				    %s AS k
				FROM account a
				CROSS JOIN entry f ON f.account_id = a.id AND f.role = 'FACT'
				CROSS JOIN ledger_transaction t ON t.id = f.transaction_id
				WHERE f.id = (SELECT min(x.id) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT')"""
			.formatted(COUNTERPARTY, ORDER_KEY);
		return jdbc.sql("""
				SELECT %s, g.fact_account, count(*) AS n, sum(g.cents) AS cents, min(g.k) AS first,
				    max(g.k) AS latest, max(CASE WHEN g.pending THEN g.k END) AS latest_pending
				FROM (%s) g
				GROUP BY 1, 2, 3, 4, 5, 6, 7
				ORDER BY first""".formatted(COUNTERPARTY.replace("f.", "g."), perTransaction))
			.query((rs, i) -> tally(rs))
			.list();
	}

	@Override
	public Map<String, List<CounterpartyTally>> byIdentity(Collection<Long> payeeIds, Collection<String> keys) {
		List<Long> ids = List.copyOf(new LinkedHashSet<>(payeeIds));
		List<String> names = List.copyOf(new LinkedHashSet<>(keys));
		List<String> any = new ArrayList<>();
		Map<String, Object> params = new HashMap<>();
		if (!ids.isEmpty()) {
			any.add("r.payee_id IN (:payeeIds)");
			params.put("payeeIds", ids);
		}
		if (!names.isEmpty()) {
			any.add("(r.payee_id IS NULL AND r.counterparty_key IN (:keys))");
			params.put("keys", names);
		}
		Map<String, List<CounterpartyTally>> found = new LinkedHashMap<>();
		if (any.isEmpty()) {
			return found;
		}
		// a resolução das identidades pedidas pelos índices dela, e dali a transação e o primeiro fato pelas chaves
		String perTransaction = """
				SELECT CASE WHEN r.payee_id IS NOT NULL THEN 'payee:' || r.payee_id
				        ELSE 'key:' || r.counterparty_key END AS identity, %s,
				    CASE WHEN (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT') = 1
				        THEN f.account_id END AS fact_account,
				    (SELECT sum(CAST(round(x.amount * 100) AS INTEGER)) FROM entry x
				        WHERE x.transaction_id = t.id AND x.role = 'FACT') AS cents,
				    EXISTS (SELECT 1 FROM entry x JOIN account s ON s.id = x.account_id
				        WHERE x.transaction_id = t.id AND s.system_code = 'SUSPENSE') AS pending,
				    %s AS k
				FROM transaction_resolution r
				CROSS JOIN ledger_transaction t ON t.id = r.transaction_id
				CROSS JOIN entry f ON f.transaction_id = t.id AND f.role = 'FACT'
				WHERE %s
				    AND f.id = (SELECT min(x.id) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT')"""
			.formatted(COUNTERPARTY, ORDER_KEY, "(" + String.join(" OR ", any) + ")");
		jdbc.sql("""
				SELECT g.identity, %s, g.fact_account, count(*) AS n, sum(g.cents) AS cents, min(g.k) AS first,
				    max(g.k) AS latest, max(CASE WHEN g.pending THEN g.k END) AS latest_pending
				FROM (%s) g
				GROUP BY 1, 2, 3, 4, 5, 6, 7, 8
				ORDER BY first""".formatted(COUNTERPARTY.replace("f.", "g."), perTransaction))
			.params(params)
			.query((RowCallbackHandler) rs -> found.computeIfAbsent(rs.getString("identity"), k -> new ArrayList<>())
				.add(tally(rs)));
		return found;
	}

	/** Um grupo de {@link #byCounterparty} (ou de {@link #byIdentity}) lido da linha. */
	private static CounterpartyTally tally(ResultSet rs) throws SQLException {
		long factAccount = rs.getLong("fact_account");
		Long factAccountId = rs.wasNull() ? null : factAccount;
		String pending = rs.getString("latest_pending");
		return new CounterpartyTally(counterparty(rs), factAccountId, rs.getInt("n"),
				BigDecimal.valueOf(rs.getLong("cents"), 2), at(rs.getString("first")), at(rs.getString("latest")),
				pending == null ? null : at(pending));
	}

	/** A transação pela chave de ordem ({@link #ORDER_KEY}): a data e o id. */
	private static CounterpartyTally.At at(String key) {
		int space = key.indexOf(' ');
		return new CounterpartyTally.At(LocalDate.parse(key.substring(0, space)), Long.parseLong(key.substring(space + 1)));
	}

	/** A contraparte informada nas colunas {@link #COUNTERPARTY}, como o Livro a monta ao ler o lançamento. */
	public static ReportedCounterparty counterparty(ResultSet rs) throws SQLException {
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
}
