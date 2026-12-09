package dev.financas.classification.infra.payee;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.infra.Chunks;
import dev.financas.classification.infra.StampColumns;
import dev.financas.history.application.TransactionReads;

/**
 * Os favorecidos com {@link JdbcClient}; os identificadores numa tabela própria, trocados a cada gravação.
 *
 * <p>
 * Os favorecidos pelo id passam pelo {@link TransactionReads} (ADR-0053): na mesma transação do banco, o caso de uso,
 * o "antes" do histórico e o classificador do fechamento não releem o mesmo favorecido. Só este repositório grava
 * {@code payee} e {@code payee_identifier} (a tabela dos identificadores cai em cascata com o favorecido, aqui mesmo), e
 * toda gravação esquece o tipo.
 */
@Repository
public class JdbcPayeeRepository implements PayeeRepository {

	/** O tipo dos favorecidos pelo id no {@link TransactionReads}. */
	private static final String KIND = "payee";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem transação do Spring (os testes de repositório): toda leitura vai ao banco. */
	public JdbcPayeeRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcPayeeRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	@Override
	public List<Payee> findAll() {
		return load("1 = 1", Map.of());
	}

	@Override
	public List<Payee> findAfter(long afterId, int limit) {
		return load("p.id IN (SELECT id FROM payee WHERE id > :after ORDER BY id LIMIT :limit)",
				Map.of("after", afterId, "limit", limit));
	}

	@Override
	public int count() {
		return jdbc.sql("SELECT count(*) FROM payee").query(Integer.class).single();
	}

	@Override
	public Optional<Payee> findById(long id) {
		return Optional.ofNullable(byIds(List.of(id)).get(id));
	}

	/** O dono de um identificador, no {@link TransactionReads} (o mesmo tipo dos favorecidos pelo id). */
	private record OwnerOf(PayeeIdentifier identifier) {
	}

	@Override
	public List<Payee> findOwners(Collection<PayeeIdentifier> identifiers) {
		Map<Long, Payee> found = new TreeMap<>();
		reads.readAll(KIND, identifiers.stream().map(OwnerOf::new).toList(), this::owners)
			.values()
			.forEach(payee -> found.put(payee.id(), payee));
		return List.copyOf(found.values());
	}

	/** Os donos dos identificadores, numa consulta por pedaço; o identificador sem dono não volta. */
	private Map<OwnerOf, Payee> owners(List<OwnerOf> keys) {
		Map<OwnerOf, Payee> owners = new HashMap<>();
		for (List<OwnerOf> chunk : Chunks.of(keys, Chunks.SIZE / 2)) {
			StringBuilder values = new StringBuilder();
			Map<String, Object> params = new HashMap<>();
			for (int i = 0; i < chunk.size(); i++) {
				values.append(i == 0 ? "" : ", ").append("(:k").append(i).append(", :v").append(i).append(')');
				params.put("k" + i, chunk.get(i).identifier().kind().name());
				params.put("v" + i, chunk.get(i).identifier().value());
			}
			load("p.id IN (SELECT o.payee_id FROM payee_identifier o WHERE (o.kind, o.value) IN (VALUES " + values
					+ "))", params)
				.forEach(payee -> payee.identifiers().forEach(identifier -> owners.put(new OwnerOf(identifier), payee)));
		}
		return owners;
	}

	@Override
	public List<Payee> findByIds(Collection<Long> ids) {
		return List.copyOf(new TreeMap<>(byIds(ids)).values());
	}

	/** Os favorecidos pelo id, os que a transação do banco ainda não leu numa consulta por pedaço. */
	private Map<Long, Payee> byIds(Collection<Long> ids) {
		return reads.readAll(KIND, ids, missing -> {
			Map<Long, Payee> found = new HashMap<>();
			for (List<Long> chunk : Chunks.of(missing)) {
				load("p.id IN (:ids)", Map.of("ids", chunk)).forEach(payee -> found.put(payee.id(), payee));
			}
			return found;
		});
	}

	@Override
	public Payee save(Payee payee) {
		reads.wrote(KIND);
		long id;
		// com id, o UPDATE primeiro: sem uma leitura para saber se o favorecido existe (#565)
		if (payee.id() != null && jdbc.sql("""
				UPDATE payee SET nickname = :nickname, created_at = :createdAt, updated_at = :updatedAt
				WHERE id = :id""")
			.param("id", payee.id())
			.param("nickname", payee.nickname())
			.param("createdAt", StampColumns.createdAt(payee.stamp()))
			.param("updatedAt", StampColumns.updatedAt(payee.stamp()))
			.update() > 0) {
			id = payee.id();
			jdbc.sql("DELETE FROM payee_identifier WHERE payee_id = :id").param("id", id).update();
		}
		else {
			KeyHolder key = new GeneratedKeyHolder();
			jdbc.sql("""
					INSERT INTO payee (id, nickname, created_at, updated_at)
					VALUES (:id, :nickname, :createdAt, :updatedAt)""")
				.param("id", payee.id())
				.param("nickname", payee.nickname())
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
		reads.wrote(KIND);
		jdbc.sql("DELETE FROM payee WHERE id = :id").param("id", id).update();
	}

	/**
	 * Tira de outros favorecidos os identificadores de {@code payee}. Só o desfazer usa: ao recriar o
	 * favorecido absorvido numa junção, os identificadores dele ainda estão no que ficou, que volta
	 * logo depois no mesmo desfazer (o conflito pelo estado já garantiu que a alteração inteira volta).
	 */
	void releaseIdentifiersFor(Payee payee) {
		reads.wrote(KIND);
		for (PayeeIdentifier identifier : payee.identifiers()) {
			jdbc.sql("DELETE FROM payee_identifier WHERE kind = :kind AND value = :value AND payee_id <> :payee")
				.param("kind", identifier.kind().name())
				.param("value", identifier.value())
				.param("payee", payee.id())
				.update();
		}
	}

	private List<Payee> load(String where, Map<String, ?> params) {
		record Header(String nickname, Stamp stamp) {
		}
		Map<Long, Header> headers = new LinkedHashMap<>();
		jdbc.sql("SELECT p.* FROM payee p WHERE " + where + " ORDER BY p.id").params(params).query((rs, i) -> {
			return headers.put(rs.getLong("id"), new Header(rs.getString("nickname"), StampColumns.read(rs)));
		}).list();
		if (headers.isEmpty()) {
			return List.of();
		}
		Map<Long, List<PayeeIdentifier>> identifiers = new LinkedHashMap<>();
		jdbc.sql("SELECT i.* FROM payee_identifier i JOIN payee p ON p.id = i.payee_id WHERE " + where)
			.params(params)
			.query((rs, i) -> identifiers.computeIfAbsent(rs.getLong("payee_id"), k -> new ArrayList<>())
				.add(new PayeeIdentifier(PayeeIdentifier.Kind.valueOf(rs.getString("kind")), rs.getString("value"))))
			.list();
		List<Payee> result = new ArrayList<>();
		headers.forEach((payeeId, h) -> result.add(new Payee(payeeId,
				new TreeSet<>(identifiers.getOrDefault(payeeId, List.of())), h.nickname(), h.stamp())));
		return result;
	}
}
