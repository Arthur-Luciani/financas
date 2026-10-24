package dev.financas.classification.infra.payee;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.infra.StampColumns;

/** Os favorecidos com {@link JdbcClient}; os identificadores numa tabela própria, trocados a cada gravação. */
@Repository
public class JdbcPayeeRepository implements PayeeRepository {

	private final JdbcClient jdbc;

	public JdbcPayeeRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Payee> findAll() {
		return load("1 = 1", null);
	}

	@Override
	public Optional<Payee> findById(long id) {
		return load("p.id = :id", id).stream().findFirst();
	}

	@Override
	public Payee save(Payee payee) {
		long id;
		if (payee.id() != null && exists(payee.id())) {
			id = payee.id();
			jdbc.sql("""
					UPDATE payee SET nickname = :nickname, default_account_id = :account, self = :self,
					    created_at = :createdAt, updated_at = :updatedAt
					WHERE id = :id""")
				.param("id", id)
				.param("nickname", payee.nickname())
				.param("account", payee.defaultAccountId())
				.param("self", payee.self() ? 1 : 0)
				.param("createdAt", StampColumns.createdAt(payee.stamp()))
				.param("updatedAt", StampColumns.updatedAt(payee.stamp()))
				.update();
			jdbc.sql("DELETE FROM payee_identifier WHERE payee_id = :id").param("id", id).update();
		}
		else {
			KeyHolder key = new GeneratedKeyHolder();
			jdbc.sql("""
					INSERT INTO payee (id, nickname, default_account_id, self, created_at, updated_at)
					VALUES (:id, :nickname, :account, :self, :createdAt, :updatedAt)""")
				.param("id", payee.id())
				.param("nickname", payee.nickname())
				.param("account", payee.defaultAccountId())
				.param("self", payee.self() ? 1 : 0)
				.param("createdAt", StampColumns.createdAt(payee.stamp()))
				.param("updatedAt", StampColumns.updatedAt(payee.stamp()))
				.update(key);
			id = payee.id() != null ? payee.id() : key.getKey().longValue();
		}
		for (PayeeIdentifier identifier : payee.identifiers()) {
			jdbc.sql("INSERT INTO payee_identifier (kind, value, payee_id) VALUES (:kind, :value, :payee)")
				.param("kind", identifier.kind().name())
				.param("value", identifier.value())
				.param("payee", id)
				.update();
		}
		return findById(id).orElseThrow();
	}

	@Override
	public void delete(long id) {
		jdbc.sql("DELETE FROM payee WHERE id = :id").param("id", id).update();
	}

	/**
	 * Tira de outros favorecidos os identificadores de {@code payee}. Só o desfazer usa: ao recriar o
	 * favorecido absorvido numa junção, os identificadores dele ainda estão no que ficou, que volta
	 * logo depois no mesmo desfazer (o conflito pelo estado já garantiu que o lote inteiro volta).
	 */
	void releaseIdentifiersFor(Payee payee) {
		for (PayeeIdentifier identifier : payee.identifiers()) {
			jdbc.sql("DELETE FROM payee_identifier WHERE kind = :kind AND value = :value AND payee_id <> :payee")
				.param("kind", identifier.kind().name())
				.param("value", identifier.value())
				.param("payee", payee.id())
				.update();
		}
	}

	private boolean exists(long id) {
		return jdbc.sql("SELECT count(*) FROM payee WHERE id = :id").param("id", id).query(Integer.class).single() > 0;
	}

	private List<Payee> load(String where, Long id) {
		record Header(String nickname, Long defaultAccountId, boolean self, Stamp stamp) {
		}
		Map<Long, Header> headers = new LinkedHashMap<>();
		var headerQuery = jdbc.sql("SELECT p.* FROM payee p WHERE " + where + " ORDER BY p.id");
		(id == null ? headerQuery : headerQuery.param("id", id)).query((rs, i) -> {
			long account = rs.getLong("default_account_id");
			Long defaultAccountId = rs.wasNull() ? null : account;
			return headers.put(rs.getLong("id"),
					new Header(rs.getString("nickname"), defaultAccountId, rs.getInt("self") == 1, StampColumns.read(rs)));
		}).list();
		if (headers.isEmpty()) {
			return List.of();
		}
		Map<Long, List<PayeeIdentifier>> identifiers = new LinkedHashMap<>();
		var identifierQuery = jdbc.sql("SELECT i.* FROM payee_identifier i JOIN payee p ON p.id = i.payee_id WHERE "
				+ where);
		(id == null ? identifierQuery : identifierQuery.param("id", id))
			.query((rs, i) -> identifiers.computeIfAbsent(rs.getLong("payee_id"), k -> new ArrayList<>())
				.add(new PayeeIdentifier(PayeeIdentifier.Kind.valueOf(rs.getString("kind")), rs.getString("value"))))
			.list();
		List<Payee> result = new ArrayList<>();
		headers.forEach((payeeId, h) -> result.add(new Payee(payeeId,
				new TreeSet<>(identifiers.getOrDefault(payeeId, List.of())), h.nickname(), h.defaultAccountId(),
				h.self(), h.stamp())));
		return result;
	}
}
