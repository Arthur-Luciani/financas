package dev.financas.classification.infra.resolution;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.domain.classifier.NameSource;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.infra.Chunks;
import dev.financas.history.application.TransactionReads;

/** A resolução gravada, uma linha por transação; some junto com ela (FK em cascata). */
@Repository
public class JdbcResolutionRepository implements ResolutionRepository {

	/**
	 * As resoluções lidas na transação do banco, pelo id da transação (ADR-0053): o tipo que some com a transação
	 * apagada, que o repositório das transações esquece (#565, etapa 8).
	 */
	private static final String KIND = TransactionReads.GONE_WITH_TRANSACTION;

	/** As chaves do último lote lido ({@link #findByTransactions}), que o lote seguinte esquece. */
	private static final String LOT_KIND = "resolution-lot";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem o {@link TransactionReads}: toda leitura vai ao banco (os testes de repositório sem Spring). */
	public JdbcResolutionRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcResolutionRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	/** Pela peça (ADR-0053): a que esta transação do banco já leu não volta a ele. */
	@Override
	public Optional<Resolution> find(long transactionId) {
		return Optional.ofNullable(reads.readAll(KIND, List.of(transactionId), this::load).get(transactionId));
	}

	@Override
	public List<Long> transactionsOfDocument(String cnpj, Collection<Long> payeeIds) {
		// a expressão é a do índice da V25; os favorecidos vão pela resolução gravada (o índice da V22)
		Set<Long> found = new TreeSet<>(jdbc.sql("""
				SELECT e.transaction_id FROM entry e WHERE e.role = 'FACT' AND e.counterparty_document IS NOT NULL
				    AND replace(replace(replace(replace(e.counterparty_document, '.', ''), '/', ''), '-', ''), ' ', '')
				        = :cnpj""")
			.param("cnpj", cnpj)
			.query(Long.class)
			.list());
		for (List<Long> chunk : Chunks.of(new LinkedHashSet<>(payeeIds))) {
			found.addAll(jdbc.sql("SELECT transaction_id FROM transaction_resolution WHERE payee_id IN (:ids)")
				.param("ids", chunk)
				.query(Long.class)
				.list());
		}
		return List.copyOf(found);
	}

	@Override
	public Map<Long, RuleUse> ruleUses() {
		// parte das regras (cadastro) para as resoluções que as citam, pelos índices da V23; o UNION conta a
		// transação uma vez por regra, mesmo que ela a siga por mais de uma coluna
		Map<Long, RuleUse> uses = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT f.rule_id, count(*) AS n, max(t.date) AS last FROM (
				    SELECT ru.id AS rule_id, r.transaction_id FROM rule ru
				        CROSS JOIN transaction_resolution r ON r.account_rule_id = ru.id
				    UNION SELECT ru.id, r.transaction_id FROM rule ru
				        CROSS JOIN transaction_resolution r ON r.name_rule_id = ru.id
				    UNION SELECT ru.id, r.transaction_id FROM rule ru
				        CROSS JOIN transaction_resolution r ON r.extraordinary_rule_id = ru.id
				) f CROSS JOIN ledger_transaction t ON t.id = f.transaction_id
				GROUP BY f.rule_id ORDER BY f.rule_id""")
			.query((rs, i) -> uses.put(rs.getLong("rule_id"),
					new RuleUse(rs.getInt("n"), LocalDate.parse(rs.getString("last")))))
			.list();
		return uses;
	}

	@Override
	public Map<Long, PayeeUse> payeeUses(Collection<Long> payeeIds) {
		// a contagem pelo índice da V22; o nome, o da transação mais recente que o traz
		Map<Long, PayeeUse> uses = new LinkedHashMap<>();
		for (List<Long> chunk : Chunks.of(new LinkedHashSet<>(payeeIds))) {
			jdbc.sql("""
					SELECT r.payee_id, count(*) AS n, (
					    SELECT r2.payee_name FROM transaction_resolution r2
					        CROSS JOIN ledger_transaction t ON t.id = r2.transaction_id
					    WHERE r2.payee_id = r.payee_id AND r2.payee_name IS NOT NULL
					    ORDER BY t.date DESC, r2.transaction_id DESC LIMIT 1) AS last_name
					FROM transaction_resolution r WHERE r.payee_id IN (:ids) GROUP BY r.payee_id""")
				.param("ids", chunk)
				.query((rs, i) -> uses.put(rs.getLong("payee_id"), new PayeeUse(rs.getInt("n"), rs.getString("last_name"))))
				.list();
		}
		return uses;
	}

	@Override
	public Map<Long, String> lastPayeeNames(Collection<Long> payeeIds) {
		// o nome da transação mais recente de cada um, numa passada pelas resoluções deles (o índice da V22)
		Map<Long, String> names = new LinkedHashMap<>();
		for (List<Long> chunk : Chunks.of(new LinkedHashSet<>(payeeIds))) {
			jdbc.sql("""
					SELECT payee_id, payee_name FROM (
					    SELECT r.payee_id, r.payee_name, row_number() OVER (
					        PARTITION BY r.payee_id ORDER BY t.date DESC, r.transaction_id DESC) AS n
					    FROM transaction_resolution r CROSS JOIN ledger_transaction t ON t.id = r.transaction_id
					    WHERE r.payee_id IN (:ids) AND r.payee_name IS NOT NULL)
					WHERE n = 1""")
				.param("ids", chunk)
				.query((rs, i) -> names.put(rs.getLong("payee_id"), rs.getString("payee_name")))
				.list();
		}
		return names;
	}

	@Override
	public List<Long> mostUsedPayees(int limit) {
		return jdbc.sql("""
				SELECT payee_id FROM transaction_resolution WHERE payee_id IS NOT NULL
				GROUP BY payee_id ORDER BY count(*) DESC, payee_id LIMIT :limit""")
			.param("limit", limit)
			.query(Long.class)
			.list();
	}

	/**
	 * Pela peça (ADR-0053), mas só o lote de agora fica: o lote seguinte esquece o anterior ({@link #LOT_KIND}), porque
	 * quem lê em lote passa pelo livro inteiro numa transação só (a atualização das resoluções), e guardar todos faria a
	 * transação segurar todas (#565, como os lotes das transações).
	 */
	@Override
	public Map<Long, Resolution> findByTransactions(Collection<Long> transactionIds) {
		List<Long> ids = List.copyOf(new LinkedHashSet<>(transactionIds));
		List<Long> previous = reads.read(LOT_KIND, LOT_KIND, List::<Long>of);
		reads.wrote(KIND, previous.stream().filter(id -> !ids.contains(id)).toList());
		reads.wrote(LOT_KIND);
		reads.read(LOT_KIND, LOT_KIND, () -> ids);
		return reads.readAll(KIND, ids, this::load);
	}

	private Map<Long, Resolution> load(List<Long> transactionIds) {
		Map<Long, Resolution> found = new LinkedHashMap<>();
		for (List<Long> chunk : Chunks.of(transactionIds)) {
			jdbc.sql("SELECT * FROM transaction_resolution WHERE transaction_id IN (:ids)")
				.param("ids", chunk)
				.query((rs, i) -> found.put(rs.getLong("transaction_id"), map(rs)))
				.list();
		}
		return found;
	}

	@Override
	public void save(long transactionId, Resolution r) {
		reads.wrote(KIND, List.of(transactionId));
		jdbc.sql("""
				INSERT INTO transaction_resolution (transaction_id, payee_id, payee_name, payee_name_source, name, name_source,
				    name_rule_id, account_rule_id, extraordinary_rule_id, counterparty_key)
				VALUES (:id, :payeeId, :payeeName, :payeeNameSource, :name, :nameSource, :nameRuleId, :accountRuleId, :extraordinaryRuleId,
				    :counterpartyKey)
				ON CONFLICT (transaction_id) DO UPDATE SET payee_id = excluded.payee_id,
				    payee_name = excluded.payee_name, payee_name_source = excluded.payee_name_source,
				    name = excluded.name, name_source = excluded.name_source,
				    name_rule_id = excluded.name_rule_id, account_rule_id = excluded.account_rule_id,
				    extraordinary_rule_id = excluded.extraordinary_rule_id, counterparty_key = excluded.counterparty_key""")
			.param("id", transactionId)
			.param("payeeId", r.payeeId())
			.param("payeeName", r.payeeName())
			.param("payeeNameSource", r.payeeNameSource() == null ? null : r.payeeNameSource().name())
			.param("name", r.name())
			.param("nameSource", r.nameSource().name())
			.param("nameRuleId", r.nameRuleId())
			.param("accountRuleId", r.accountRuleId())
			.param("extraordinaryRuleId", r.extraordinaryRuleId())
			.param("counterpartyKey", r.counterpartyKey())
			.update();
	}

	private static Resolution map(ResultSet rs) throws SQLException {
		return new Resolution(longOrNull(rs, "payee_id"), rs.getString("payee_name"),
				sourceOrNull(rs.getString("payee_name_source")), rs.getString("name"),
				NameSource.valueOf(rs.getString("name_source")), longOrNull(rs, "name_rule_id"),
				longOrNull(rs, "account_rule_id"), longOrNull(rs, "extraordinary_rule_id"), rs.getString("counterparty_key"));
	}

	private static PayeeNameSource sourceOrNull(String value) {
		return value == null ? null : PayeeNameSource.valueOf(value);
	}

	private static Long longOrNull(ResultSet rs, String column) throws SQLException {
		long value = rs.getLong(column);
		return rs.wasNull() ? null : value;
	}
}
