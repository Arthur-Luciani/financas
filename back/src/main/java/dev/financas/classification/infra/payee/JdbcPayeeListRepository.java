package dev.financas.classification.infra.payee;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.payee.ListPayeesUseCase;
import dev.financas.classification.application.payee.PayeeListRepository;
import dev.financas.classification.infra.tally.JdbcTallyRepository;

/**
 * A lista de Favorecidos no SQL (#574, etapa 2; ADR-0055). A contagem por identidade parte das contas (cadastro) para
 * os fatos delas pelo índice de {@code entry (account_id, …)} e dali para a transação e a resolução gravada pelas
 * chaves, como o {@link JdbcTallyRepository}: nenhuma tabela que cresce é varrida, e só as linhas da página voltam.
 *
 * <p>
 * O nome mostrado, que entra na ordem e na busca, é o da resolução da primeira transação da identidade com nome
 * informado (a mesma contraparte que a tela usa); sem ela, o do cadastro: o apelido, o nome da empresa de um CNPJ dele
 * ({@code company_name}) ou o primeiro identificador. A busca compara pelo minúsculo do Java ({@code lower_root}) e a
 * ordem pela do Java ({@code COLLATE JAVA}): funções registradas na conexão pelo app ({@code SqliteFunctions}).
 */
@Repository
public class JdbcPayeeListRepository implements PayeeListRepository {

	/** O tamanho da chave de ordem ({@link JdbcTallyRepository#ORDER_KEY}): a data, um espaço e o id em 19 dígitos. */
	private static final int ORDER_KEY_LENGTH = 30;

	/** A identidade de uma linha da resolução {@code r}: o favorecido, ou a chave quando não há favorecido. */
	private static final String KEY_OF = "CASE WHEN r.payee_id IS NULL THEN r.counterparty_key END";

	/** Os itens da lista, um por identidade, com a contagem, a primeira transação e o nome mostrado. */
	private static final String ITEMS = """
			agg AS (
			    SELECT r.payee_id AS payee_id, %1$s AS ckey, count(*) AS n, min(%2$s) AS first_key,
			        min(CASE WHEN NOT is_blank(f.counterparty_name) THEN %2$s || r.payee_name END) AS named
			    FROM account a
			    CROSS JOIN entry f ON f.account_id = a.id AND f.role = 'FACT'
			    CROSS JOIN ledger_transaction t ON t.id = f.transaction_id
			    CROSS JOIN transaction_resolution r ON r.transaction_id = t.id
			    WHERE f.id = (SELECT min(x.id) FROM entry x WHERE x.transaction_id = t.id AND x.role = 'FACT')
			        AND (r.payee_id IS NOT NULL OR r.counterparty_key IS NOT NULL)
			    GROUP BY 1, 2
			),
			items AS (
			    SELECT p.id AS payee_id, NULL AS ckey, coalesce(g.n, 0) AS n, g.first_key AS first_key,
			        coalesce(substr(g.named, %3$d), p.nickname,
			            (SELECT company_name(c.trade_name, c.legal_name) FROM payee_identifier i
			                CROSS JOIN company c ON c.cnpj = i.value
			                WHERE i.payee_id = p.id AND i.kind = 'DOCUMENT' AND length(i.value) = 14
			                    AND i.value NOT GLOB '*[^0-9]*' AND c.found = 1
			                    AND company_name(c.trade_name, c.legal_name) IS NOT NULL
			                ORDER BY i.value COLLATE JAVA LIMIT 1),
			            (SELECT i.value FROM payee_identifier i WHERE i.payee_id = p.id
			                ORDER BY i.kind <> 'NAME', CASE i.kind WHEN 'DOCUMENT' THEN 0 WHEN 'ACCOUNT' THEN 1 ELSE 2 END,
			                    i.value COLLATE JAVA
			                LIMIT 1)) AS name
			    FROM payee p
			    LEFT JOIN agg g ON g.payee_id = p.id
			    UNION ALL
			    SELECT NULL, g.ckey, g.n, g.first_key, substr(g.named, %3$d) FROM agg g WHERE g.payee_id IS NULL
			)""".formatted(KEY_OF, JdbcTallyRepository.ORDER_KEY, ORDER_KEY_LENGTH + 1);

	/** Tem regra: alguma regra cita o favorecido do item {@code it} (as desligadas também). */
	private static final String WITH_RULE = "EXISTS (SELECT 1 FROM rule u WHERE u.payee_id = it.payee_id)";

	/** A busca: o nome mostrado, os identificadores (a chave, no nome sem cadastro) e as contas das regras dele. */
	private static final String SEARCH = """
			(instr(lower_root(it.name), :q) > 0
			    OR instr(lower_root(it.ckey), :q) > 0
			    OR EXISTS (SELECT 1 FROM payee_identifier i
			        WHERE i.payee_id = it.payee_id AND instr(lower_root(i.value), :q) > 0)
			    OR EXISTS (SELECT 1 FROM rule u CROSS JOIN account d ON d.id = u.counter_account_id
			        WHERE u.payee_id = it.payee_id AND instr(lower_root(d.name), :q) > 0))""";

	private final JdbcClient jdbc;

	public JdbcPayeeListRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Slice page(Query query, int limit, int offset, @Nullable Long focus) {
		if (limit < 1) {
			throw new IllegalArgumentException("A página tem ao menos um item");
		}
		List<String> where = new ArrayList<>();
		Map<String, Object> params = new HashMap<>();
		switch (query.filter()) {
			case WITH_RULE -> where.add(WITH_RULE);
			case NO_RULE -> where.add("NOT " + WITH_RULE);
			case MERGE -> where.add(merge(query.merge(), params));
			case ALL -> {
			}
		}
		if (!query.text().isEmpty()) {
			where.add(SEARCH);
			params.put("q", query.text());
		}
		params.put("limit", limit);
		params.put("offset", offset);
		params.put("focus", focus);
		String sql = """
				WITH %s,
				ordered AS (
				    SELECT it.payee_id, it.ckey, row_number() OVER (ORDER BY it.n DESC, it.name COLLATE JAVA,
				        it.payee_id IS NULL, it.payee_id, it.first_key) - 1 AS i
				    FROM items it
				    WHERE %s
				),
				start AS (
				    SELECT min(coalesce((SELECT o.i FROM ordered o WHERE o.payee_id = :focus) / :limit * :limit, :offset),
				        max(0, (count(*) - 1) / :limit * :limit)) AS s, count(*) AS total
				    FROM ordered
				)
				SELECT o.payee_id, o.ckey, s.s AS start, s.total AS total
				FROM ordered o CROSS JOIN start s
				WHERE o.i >= s.s AND o.i < s.s + :limit
				ORDER BY o.i""".formatted(ITEMS, where.isEmpty() ? "1" : String.join(" AND ", where));
		record Row(Identity identity, int start, int total) {
		}
		List<Row> rows = jdbc.sql(sql).params(params).query((rs, i) -> {
			long payeeId = rs.getLong("payee_id");
			Identity identity = rs.wasNull() ? Identity.key(rs.getString("ckey")) : Identity.payee(payeeId);
			return new Row(identity, rs.getInt("start"), rs.getInt("total"));
		}).list();
		if (rows.isEmpty()) {
			return new Slice(List.of(), 0, 0);
		}
		return new Slice(rows.stream().map(Row::identity).toList(), rows.getFirst().total(), rows.getFirst().start());
	}

	/** O filtro "Juntar?": os itens desta lista; nenhum, se ela está vazia. */
	private static String merge(Collection<Identity> merge, Map<String, Object> params) {
		List<Long> payeeIds = merge.stream().map(Identity::payeeId).filter(Objects::nonNull).toList();
		List<String> keys = merge.stream().map(Identity::key).filter(Objects::nonNull).toList();
		List<String> any = new ArrayList<>();
		if (!payeeIds.isEmpty()) {
			any.add("it.payee_id IN (:mergePayees)");
			params.put("mergePayees", payeeIds);
		}
		if (!keys.isEmpty()) {
			any.add("it.ckey IN (:mergeKeys)");
			params.put("mergeKeys", keys);
		}
		return any.isEmpty() ? "0" : "(" + String.join(" OR ", any) + ")";
	}

	@Override
	public List<String> unregisteredKeys() {
		return jdbc.sql("""
				SELECT DISTINCT counterparty_key FROM transaction_resolution
				WHERE payee_id IS NULL AND counterparty_key IS NOT NULL
				ORDER BY counterparty_key""").query(String.class).list();
	}

	@Override
	public List<Long> windowOf(Collection<Identity> identities, LocalDate from, LocalDate to, int minManual) {
		Map<String, Object> params = new HashMap<>();
		String of = of(identities, params);
		if (of == null) {
			return List.of();
		}
		params.put("from", from.toString());
		params.put("to", to.toString());
		params.put("min", minManual);
		return jdbc.sql("""
				SELECT id FROM (
				    SELECT r.transaction_id AS id,
				        sum(t.source = 'MANUAL') OVER (PARTITION BY r.payee_id, %s) AS manual
				    FROM transaction_resolution r
				    CROSS JOIN ledger_transaction t ON t.id = r.transaction_id
				    WHERE %s AND t.date >= :from AND t.date <= :to
				)
				WHERE manual >= :min
				ORDER BY id""".formatted(KEY_OF, of)).params(params).query(Long.class).list();
	}

	/**
	 * As linhas da resolução {@code r} destas identidades, pelos índices do favorecido e da chave; nulo sem nenhuma
	 * identidade.
	 */
	static @Nullable String of(Collection<Identity> identities, Map<String, Object> params) {
		List<Long> payeeIds = identities.stream().map(Identity::payeeId).filter(Objects::nonNull).distinct().toList();
		List<String> keys = identities.stream().map(Identity::key).filter(Objects::nonNull).distinct().toList();
		List<String> any = new ArrayList<>();
		if (!payeeIds.isEmpty()) {
			any.add("r.payee_id IN (:payeeIds)");
			params.put("payeeIds", payeeIds);
		}
		if (!keys.isEmpty()) {
			any.add("(r.payee_id IS NULL AND r.counterparty_key IN (:keys))");
			params.put("keys", keys);
		}
		return any.isEmpty() ? null : "(" + String.join(" OR ", any) + ")";
	}
}
