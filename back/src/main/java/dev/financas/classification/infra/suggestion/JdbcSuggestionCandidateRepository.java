package dev.financas.classification.infra.suggestion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.suggestion.SuggestionCandidateRepository;
import dev.financas.classification.infra.Chunks;
import dev.financas.classification.infra.tally.JdbcTallyRepository;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * As leituras das sugestões no SQL (#558, etapa 4). Nenhuma varre {@code entry} nem {@code ledger_transaction}: as
 * de todas as épocas partem das contas (cadastro) para os lançamentos delas pelo índice de {@code entry (account_id, …)},
 * as de um período partem do índice da data, e as que procuram por nome ou por valor usam os índices parciais dos
 * fatos (V24). O {@code CROSS JOIN} fixa a ordem no SQLite.
 */
@Repository
public class JdbcSuggestionCandidateRepository implements SuggestionCandidateRepository {

	/** O valor absoluto do fato {@code e} em centavos inteiros: a expressão do índice {@code idx_entry_fact_cents}. */
	private static String cents(String e) {
		return "CAST(round(abs(" + e + ".amount) * 100) AS INTEGER)";
	}

	/** O fato {@code e} é o único da transação dele: a transação que a busca olha ({@code Classifier.theFact}). */
	private static String onlyFact(String e) {
		return "(SELECT count(*) FROM entry x WHERE x.transaction_id = " + e + ".transaction_id AND x.role = 'FACT') = 1";
	}

	private final JdbcClient jdbc;

	public JdbcSuggestionCandidateRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<ReportedCounterparty> counterparties(Scope scope) {
		// com período, pelo índice da data; sem ele, das contas para os lançamentos delas
		String from = scope.hasPeriod() ? """
				FROM ledger_transaction t
				CROSS JOIN entry f ON f.transaction_id = t.id AND f.role = 'FACT'""" : """
				FROM account a
				CROSS JOIN entry f ON f.account_id = a.id AND f.role = 'FACT'
				CROSS JOIN ledger_transaction t ON t.id = f.transaction_id""";
		String sql = "SELECT DISTINCT " + JdbcTallyRepository.COUNTERPARTY + " " + from + " WHERE 1 = 1" + where(scope);
		List<ReportedCounterparty> found = new ArrayList<>();
		within(jdbc.sql(sql), scope).query((rs, i) -> found.add(JdbcTallyRepository.counterparty(rs))).list();
		return found;
	}

	@Override
	public List<Long> withCounterpartyNames(Scope scope, Collection<String> names, boolean withoutName) {
		String select = """
				SELECT DISTINCT f.transaction_id
				FROM entry f
				CROSS JOIN ledger_transaction t ON t.id = f.transaction_id
				WHERE f.role = 'FACT' AND""" + " ";
		Set<Long> found = new TreeSet<>();
		for (List<String> chunk : Chunks.of(new LinkedHashSet<>(names))) {
			JdbcClient.StatementSpec spec = jdbc.sql(select + "f.counterparty_name IN (:names)" + where(scope))
				.param("names", chunk);
			found.addAll(within(spec, scope).query(Long.class).list());
		}
		if (withoutName) {
			found.addAll(within(jdbc.sql(select + "f.counterparty_name IS NULL" + where(scope)), scope)
				.query(Long.class)
				.list());
		}
		return List.copyOf(found);
	}

	/** As condições do escopo sobre {@code ledger_transaction t}. */
	private static String where(Scope scope) {
		return (scope.manualOnly() ? " AND t.source = 'MANUAL'" : "")
				+ (scope.hasPeriod() ? " AND t.date BETWEEN :from AND :to" : "");
	}

	private static JdbcClient.StatementSpec within(JdbcClient.StatementSpec spec, Scope scope) {
		return scope.hasPeriod() ? spec.param("from", scope.from().toString()).param("to", scope.to().toString())
				: spec;
	}

	@Override
	public List<Long> joinCandidates(int days) {
		// os valores com um par possível (o lado que sai contra o fato de outra transação que o anula a até days dias,
		// as duas de um fato só), e depois o grupo inteiro de cada valor; a conta em centavos inteiros é exata para
		// duas casas
		return jdbc.sql("""
				WITH v AS (
				    SELECT DISTINCT %1$s AS cents
				    FROM account acc
				    CROSS JOIN entry a ON a.account_id = acc.id AND a.role = 'FACT'
				    CROSS JOIN entry b ON b.role = 'FACT' AND %2$s = %1$s
				        AND b.posted_on BETWEEN date(a.posted_on, :before) AND date(a.posted_on, :after)
				    WHERE CAST(round(a.amount * 100) AS INTEGER) < 0 AND b.transaction_id <> a.transaction_id
				        AND CAST(round(a.amount * 100) AS INTEGER) + CAST(round(b.amount * 100) AS INTEGER) = 0
				        AND %4$s AND %5$s
				)
				SELECT DISTINCT e.transaction_id
				FROM v
				CROSS JOIN entry e ON e.role = 'FACT' AND %3$s = v.cents
				WHERE %6$s
				ORDER BY e.transaction_id""".formatted(cents("a"), cents("b"), cents("e"), onlyFact("a"), onlyFact("b"),
						onlyFact("e")))
			.param("before", "-" + days + " days")
			.param("after", "+" + days + " days")
			.query(Long.class)
			.list();
	}
}
