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
import dev.financas.classification.domain.payee.CounterpartyNames;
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
 *
 * <p>
 * O "Juntar?" (#574, etapa 3; ADR-0055) é calculado por consulta, sem pares guardados ({@link #MERGES}): os nomes sem
 * cadastro saem pulando de chave em chave no índice da resolução sem favorecido; cada nome com mais de 20 letras procura
 * os começos dele por igualdade (no cadastro e nesse índice), e quem decide se é corte é o domínio
 * ({@code truncation_of}); o mesmo CNPJ base sai pelo índice de expressão do identificador. Os descartes ("São
 * diferentes") saem pela assinatura.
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

	/**
	 * A identidade como o classificador a escreve ({@code payee:3} ou {@code key:ZAMP S A}), das colunas de favorecido
	 * e de chave com o prefixo dado.
	 */
	private static String identity(String payee, String key) {
		return "CASE WHEN %1$s IS NULL THEN 'key:' || %2$s ELSE 'payee:' || %1$s END".formatted(payee, key);
	}

	/**
	 * A assinatura do par ({@code sp}/{@code sk} e {@code op}/{@code ok}), a mesma de quando o Java a montava:
	 * {@code MERGE:} e as duas identidades em ordem, que é a mesma no SQLite e no Java porque são só ASCII (a chave é
	 * {@code A-Z}, {@code 0-9} e espaço).
	 */
	static final String SIGNATURE = "'MERGE:' || min(%1$s, %2$s) || '|' || max(%1$s, %2$s)"
		.formatted(identity("sp", "sk"), identity("op", "ok"));

	/** O documento completo de 14 dígitos, sem máscara, do identificador {@code alias}: o que tem CNPJ base. */
	private static String fullCnpj(String alias) {
		return "%1$s.kind = 'DOCUMENT' AND length(%1$s.value) = 14 AND %1$s.value NOT GLOB '*[^0-9]*'".formatted(alias);
	}

	/**
	 * As sugestões de juntar de todos, num {@code WITH RECURSIVE}: {@code merges (sp, sk, op, ok, same, signature)}, o
	 * item ({@code sp} ou {@code sk}), o outro ({@code op} ou {@code ok}), se pelo mesmo CNPJ base e a assinatura, sem
	 * as dispensadas. O parâmetro {@code :minCut} é o começo mínimo ({@link CounterpartyNames#MIN_TRUNCATION}).
	 */
	private static final String MERGES = """
			ukeys(k) AS (
			    SELECT (SELECT min(uk.counterparty_key)
			        FROM transaction_resolution uk INDEXED BY idx_transaction_resolution_unregistered_key
			        WHERE uk.payee_id IS NULL AND uk.counterparty_key IS NOT NULL)
			    UNION ALL
			    SELECT (SELECT min(uk.counterparty_key)
			        FROM transaction_resolution uk INDEXED BY idx_transaction_resolution_unregistered_key
			        WHERE uk.payee_id IS NULL AND uk.counterparty_key > ukeys.k)
			    FROM ukeys WHERE ukeys.k IS NOT NULL
			),
			names(np, nk, name) AS (
			    SELECT ni.payee_id, NULL, ni.value FROM payee_identifier ni WHERE ni.kind = 'NAME'
			    UNION ALL
			    SELECT NULL, ukeys.k, ukeys.k FROM ukeys WHERE ukeys.k IS NOT NULL
			),
			cuts(np, nk, name, n) AS (
			    SELECT nm.np, nm.nk, nm.name, :minCut FROM names nm WHERE length(nm.name) > :minCut
			    UNION ALL
			    SELECT cuts.np, cuts.nk, cuts.name, cuts.n + 1 FROM cuts WHERE cuts.n + 1 < length(cuts.name)
			),
			truncated(sp, sk, lp, lk) AS (
			    SELECT si.payee_id, NULL, ct.np, ct.nk FROM cuts ct
			    CROSS JOIN payee_identifier si ON si.kind = 'NAME' AND si.value = substr(ct.name, 1, ct.n)
			    WHERE (ct.np IS NULL OR si.payee_id <> ct.np) AND truncation_of(si.value, ct.name)
			    UNION ALL
			    SELECT NULL, substr(ct.name, 1, ct.n), ct.np, ct.nk FROM cuts ct
			    WHERE EXISTS (SELECT 1 FROM transaction_resolution sr
			            WHERE sr.payee_id IS NULL AND sr.counterparty_key = substr(ct.name, 1, ct.n))
			        AND truncation_of(substr(ct.name, 1, ct.n), ct.name)
			),
			companies(ap, bp) AS (
			    SELECT ca.payee_id, cb.payee_id FROM payee_identifier ca
			    CROSS JOIN payee_identifier cb ON substr(cb.value, 1, 8) = substr(ca.value, 1, 8) AND %1$s
			    WHERE %2$s AND cb.payee_id <> ca.payee_id
			),
			pairs(sp, sk, op, ok, same) AS (
			    SELECT tr.sp, tr.sk, tr.lp, tr.lk, 0 FROM truncated tr
			    UNION ALL
			    SELECT tr.lp, tr.lk, tr.sp, tr.sk, 0 FROM truncated tr
			    UNION ALL
			    SELECT cp.ap, NULL, cp.bp, NULL, 1 FROM companies cp
			),
			signed(sp, sk, op, ok, same, signature) AS (
			    SELECT sp, sk, op, ok, max(same), %3$s FROM pairs GROUP BY sp, sk, op, ok
			),
			merges AS MATERIALIZED (
			    SELECT sg.* FROM signed sg
			    WHERE NOT EXISTS (SELECT 1 FROM payee_merge_dismissed md WHERE md.signature = sg.signature)
			)""".formatted(fullCnpj("cb"), fullCnpj("ca"), SIGNATURE);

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
			case MERGE -> where.add(
					"(it.payee_id IN (SELECT mg.sp FROM merges mg) OR it.ckey IN (SELECT mg.sk FROM merges mg))");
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
		params.put("minCut", CounterpartyNames.MIN_TRUNCATION);
		String sql = """
				WITH RECURSIVE %s,
				%s,
				ordered AS (
				    SELECT it.payee_id, it.ckey, row_number() OVER (ORDER BY it.n DESC, it.name COLLATE JAVA,
				        it.payee_id IS NULL, it.payee_id, it.first_key) - 1 AS i
				    FROM items it
				    WHERE %s
				),
				start AS (
				    SELECT min(coalesce((SELECT o.i FROM ordered o WHERE o.payee_id = :focus) / :limit * :limit, :offset),
				        max(0, (count(*) - 1) / :limit * :limit)) AS s, count(*) AS total,
				        (SELECT count(*) FROM (SELECT DISTINCT mc.sp, mc.sk FROM merges mc)) AS merging
				    FROM ordered
				)
				SELECT o.payee_id, o.ckey, s.s AS start, s.total AS total, s.merging AS merging
				FROM start s LEFT JOIN ordered o ON o.i >= s.s AND o.i < s.s + :limit
				ORDER BY o.i""".formatted(MERGES, ITEMS, where.isEmpty() ? "1" : String.join(" AND ", where));
		record Row(@Nullable Identity identity, int start, int total, int merging) {
		}
		// a linha do começo vem sempre, com a contagem do chip; sem item, a página está vazia
		List<Row> rows = jdbc.sql(sql).params(params).query((rs, i) -> {
			long payeeId = rs.getLong("payee_id");
			Identity identity = !rs.wasNull() ? Identity.payee(payeeId)
					: rs.getString("ckey") == null ? null : Identity.key(rs.getString("ckey"));
			return new Row(identity, rs.getInt("start"), rs.getInt("total"), rs.getInt("merging"));
		}).list();
		Row first = rows.getFirst();
		List<Identity> items = rows.stream().map(Row::identity).filter(Objects::nonNull).toList();
		return items.isEmpty() ? new Slice(List.of(), 0, 0, first.merging())
				: new Slice(items, first.total(), first.start(), first.merging());
	}

	@Override
	public List<Merge> merges(Collection<Identity> of) {
		Map<String, Object> params = new HashMap<>();
		List<Long> payeeIds = of.stream().map(Identity::payeeId).filter(Objects::nonNull).distinct().toList();
		List<String> keys = of.stream().map(Identity::key).filter(Objects::nonNull).distinct().toList();
		List<String> any = new ArrayList<>();
		if (!payeeIds.isEmpty()) {
			any.add("m.sp IN (:payeeIds)");
			params.put("payeeIds", payeeIds);
		}
		if (!keys.isEmpty()) {
			any.add("m.sk IN (:keys)");
			params.put("keys", keys);
		}
		if (any.isEmpty()) {
			return List.of();
		}
		params.put("minCut", CounterpartyNames.MIN_TRUNCATION);
		return jdbc.sql(mergesQuery(String.join(" OR ", any)))
			.params(params)
			.query((rs, i) -> new Merge(identity(rs, "sp", "sk"), identity(rs, "op", "ok"), rs.getInt("same") == 1,
					rs.getString("signature")))
			.list();
	}

	/**
	 * As sugestões de juntar ({@code merges m}) que passam no filtro {@code where}, na ordem de cada item e dos outros:
	 * o cadastro por id, depois os nomes sem cadastro pela chave.
	 */
	static String mergesQuery(String where) {
		return """
				WITH RECURSIVE %s
				SELECT m.sp, m.sk, m.op, m.ok, m.same, m.signature FROM merges m
				WHERE %s
				ORDER BY m.sp IS NULL, m.sp, m.sk, m.op IS NULL, m.op, m.ok""".formatted(MERGES, where);
	}

	/** A identidade das colunas de favorecido e de chave de uma linha. */
	private static Identity identity(java.sql.ResultSet rs, String payee, String key) throws java.sql.SQLException {
		long payeeId = rs.getLong(payee);
		return rs.wasNull() ? Identity.key(rs.getString(key)) : Identity.payee(payeeId);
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
