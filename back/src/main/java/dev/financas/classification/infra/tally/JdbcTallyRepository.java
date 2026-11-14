package dev.financas.classification.infra.tally;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
	static final String COUNTERPARTY = """
			f.counterparty_name, f.counterparty_document, f.counterparty_person_type, f.counterparty_bank,
			f.counterparty_branch, f.counterparty_account_number""";

	/** A chave de ordem de uma transação: a data e o id, como o Livro as lê ({@code ORDER BY t.date, t.id}). */
	static final String ORDER_KEY = "t.date || ' ' || printf('%019d', t.id)";

	private final JdbcClient jdbc;

	public JdbcTallyRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<CategoryGuesses.Tally> classified() {
		return jdbc.sql("SELECT " + COUNTERPARTY + """
				,
				    CASE WHEN CAST(f.amount AS REAL) < 0 THEN 'OUT' ELSE 'IN' END AS direction,
				    c.account_id, count(*) AS n, max(t.date) AS latest, min(""" + ORDER_KEY + """
				) AS first
				FROM account a
				CROSS JOIN entry c ON c.account_id = a.id AND c.role = 'COUNTER'
				CROSS JOIN ledger_transaction t ON t.id = c.transaction_id
				CROSS JOIN entry f ON f.transaction_id = t.id AND f.role = 'FACT'
				WHERE (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'COUNTER') = 1
				    AND (SELECT count(*) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT') = 1
				    AND NOT EXISTS (SELECT 1 FROM entry x JOIN account s ON s.id = x.account_id
				        WHERE x.transaction_id = t.id AND s.system_code = 'SUSPENSE')
				GROUP BY 1, 2, 3, 4, 5, 6, 7, 8
				ORDER BY first""")
			.query((rs, i) -> new CategoryGuesses.Tally(counterparty(rs), Direction.valueOf(rs.getString("direction")),
					rs.getLong("account_id"), rs.getInt("n"), LocalDate.parse(rs.getString("latest"))))
			.list();
	}

	/** A contraparte informada nas colunas {@link #COUNTERPARTY}, como o Livro a monta ao ler o lançamento. */
	static ReportedCounterparty counterparty(ResultSet rs) throws SQLException {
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
