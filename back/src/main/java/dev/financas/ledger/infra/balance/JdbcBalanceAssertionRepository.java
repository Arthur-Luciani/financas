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
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.history.application.TransactionReads;
import dev.financas.ledger.application.balance.BalanceAssertionRepository;
import dev.financas.ledger.domain.balance.BalanceAssertion;

/**
 * As âncoras de saldo com {@link JdbcClient}. As âncoras de uma conta passam pelo {@link TransactionReads} (ADR-0053):
 * a âncora gravada e o fechamento da alteração, que refazem a abertura, não releem as mesmas. Só este repositório grava
 * {@code balance_assertion}, e a gravação esquece a conta da âncora.
 */
@Repository
public class JdbcBalanceAssertionRepository implements BalanceAssertionRepository {

	/** O tipo das âncoras por conta no {@link TransactionReads}. */
	private static final String KIND = "anchor";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem transação do Spring (os testes de repositório): toda leitura vai ao banco. */
	public JdbcBalanceAssertionRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcBalanceAssertionRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	@Override
	public List<BalanceAssertion> findByAccount(long accountId) {
		return reads.readAll(KIND, List.of(accountId), this::load).getOrDefault(accountId, List.of());
	}

	/** Só as contas com alguma âncora, cada uma com as dela por data. */
	@Override
	public Map<Long, List<BalanceAssertion>> findByAccounts(Collection<Long> accountIds) {
		Map<Long, List<BalanceAssertion>> byAccount = new LinkedHashMap<>();
		reads.readAll(KIND, new TreeSet<>(accountIds), this::load).forEach((account, anchors) -> {
			if (!anchors.isEmpty()) {
				byAccount.put(account, anchors);
			}
		});
		return byAccount;
	}

	/** Quantas contas por consulta. */
	private static final int MAX_IDS = 400;

	/** As âncoras das contas numa consulta (por pedaço de ids), por data; a conta sem âncora fica com a lista vazia. */
	private Map<Long, List<BalanceAssertion>> load(List<Long> accountIds) {
		Map<Long, List<BalanceAssertion>> byAccount = new LinkedHashMap<>();
		accountIds.forEach(id -> byAccount.put(id, new ArrayList<>()));
		// em pedaços, abaixo do limite de parâmetros do SQLite
		for (int from = 0; from < accountIds.size(); from += MAX_IDS) {
			jdbc.sql("""
					SELECT account_id, date, balance, source_record_id FROM balance_assertion
					WHERE account_id IN (:accounts) ORDER BY account_id, date""")
				.param("accounts", accountIds.subList(from, Math.min(accountIds.size(), from + MAX_IDS)))
				.query((rs, i) -> assertion(rs))
				.list()
				.forEach(anchor -> byAccount.get(anchor.accountId()).add(anchor));
		}
		Map<Long, List<BalanceAssertion>> immutable = new LinkedHashMap<>();
		byAccount.forEach((id, anchors) -> immutable.put(id, List.copyOf(anchors)));
		return immutable;
	}

	private static BalanceAssertion assertion(ResultSet rs) throws SQLException {
		long source = rs.getLong("source_record_id");
		Long sourceRecordId = rs.wasNull() ? null : source;
		return new BalanceAssertion(rs.getLong("account_id"), LocalDate.parse(rs.getString("date")),
				new BigDecimal(rs.getString("balance")), sourceRecordId);
	}

	@Override
	public void save(BalanceAssertion assertion) {
		reads.wrote(KIND, List.of(assertion.accountId()));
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
