package dev.financas.classification.infra.order;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.history.application.DomainEventPublisher;

/** Os resultados da busca de pedidos, na tabela {@code order_search}. Depois de gravar, publica os eventos (ADR-0045). */
@Repository
public class JdbcOrderSearchRepository implements OrderSearchRepository {

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final DomainEventPublisher events;

	public JdbcOrderSearchRepository(JdbcClient jdbc, JsonMapper json, DomainEventPublisher events) {
		this.jdbc = jdbc;
		this.json = json;
		this.events = events;
	}

	private static final String COLUMNS = "transaction_id, result, order_date, items, reader, message_id, named_at";

	@Override
	public Optional<OrderSearch> findByTransactionId(long transactionId) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM order_search WHERE transaction_id = :tx")
			.param("tx", transactionId)
			.query(this::search)
			.optional();
	}

	@Override
	public Map<Long, OrderSearch> findByTransactionIds(Collection<Long> transactionIds) {
		Map<Long, OrderSearch> found = new LinkedHashMap<>();
		for (List<Long> chunk : chunks(transactionIds)) {
			jdbc.sql("SELECT " + COLUMNS + " FROM order_search WHERE transaction_id IN (:ids)")
				.param("ids", chunk)
				.query(this::search)
				.list()
				.forEach(search -> found.put(search.transactionId(), search));
		}
		return found;
	}

	@Override
	public Set<Long> searchedAmong(Collection<Long> transactionIds) {
		Set<Long> found = new HashSet<>();
		for (List<Long> chunk : chunks(transactionIds)) {
			found.addAll(jdbc.sql("SELECT transaction_id FROM order_search WHERE transaction_id IN (:ids)")
				.param("ids", chunk)
				.query(Long.class)
				.list());
		}
		return found;
	}

	@Override
	public boolean isFound(long transactionId) {
		return jdbc.sql("SELECT count(*) FROM order_search WHERE transaction_id = :tx AND result = 'FOUND'")
			.param("tx", transactionId)
			.query(Integer.class)
			.single() > 0;
	}

	/** Quantos ids por consulta: o {@code IN (…)} não passa do teto de parâmetros do SQLite. */
	private static final int IDS_PER_QUERY = 400;

	private static List<List<Long>> chunks(Collection<Long> ids) {
		List<Long> all = ids.stream().distinct().sorted().toList();
		List<List<Long>> chunks = new ArrayList<>();
		for (int from = 0; from < all.size(); from += IDS_PER_QUERY) {
			chunks.add(all.subList(from, Math.min(all.size(), from + IDS_PER_QUERY)));
		}
		return chunks;
	}

	private OrderSearch search(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		SearchOutcome outcome = switch (Kind.valueOf(rs.getString("result"))) {
			case FOUND -> new SearchOutcome.Found(read(rs));
			case NOTHING -> new SearchOutcome.Nothing();
			case AMBIGUOUS -> new SearchOutcome.Ambiguous();
		};
		return new OrderSearch(rs.getLong("transaction_id"), outcome, rs.getString("named_at") != null);
	}

	@Override
	public Optional<Instant> searchedAt(long transactionId) {
		return jdbc.sql("SELECT searched_at FROM order_search WHERE transaction_id = :tx")
			.param("tx", transactionId)
			.query(String.class)
			.optional()
			.map(Instant::parse);
	}

	@Override
	public List<Stored> findFoundByMessageId(String messageId) {
		return jdbc.sql("""
				SELECT transaction_id, order_date, items, reader, message_id
				FROM order_search WHERE result = 'FOUND' AND message_id = :message""")
			.param("message", messageId)
			.query((rs, i) -> new Stored(rs.getLong("transaction_id"), read(rs)))
			.list();
	}

	private ReadOrder read(java.sql.ResultSet rs) throws java.sql.SQLException {
		Order order = new Order(LocalDate.parse(rs.getString("order_date")),
				Arrays.asList(json.readValue(rs.getString("items"), String[].class)));
		return new ReadOrder(order, rs.getString("reader"), rs.getString("message_id"));
	}

	@Override
	public void markNamed(long transactionId, Instant at) {
		jdbc.sql("UPDATE order_search SET named_at = :at WHERE transaction_id = :id")
			.param("at", at.toString())
			.param("id", transactionId)
			.update();
	}

	@Override
	public void save(OrderSearch search, Instant at) {
		SearchOutcome outcome = search.outcome();
		ReadOrder read = outcome instanceof SearchOutcome.Found found ? found.read() : null;
		Order order = read == null ? null : read.order();
		jdbc.sql("""
				INSERT INTO order_search (transaction_id, result, order_date, items, reader, message_id, searched_at)
				VALUES (:tx, :result, :date, :items, :reader, :message, :at)
				ON CONFLICT (transaction_id) DO UPDATE SET result = excluded.result, order_date = excluded.order_date,
					items = excluded.items, reader = excluded.reader, message_id = excluded.message_id,
					searched_at = excluded.searched_at""")
			.param("tx", search.transactionId())
			.param("result", kind(outcome).name())
			.param("date", order == null ? null : order.date().toString())
			.param("items", order == null ? null : json.writeValueAsString(order.items()))
			.param("reader", read == null ? null : read.reader())
			.param("message", read == null ? null : read.messageId())
			.param("at", at.toString())
			.update();
		events.publishAll(search, search.transactionId());
	}

	private enum Kind {
		FOUND, NOTHING, AMBIGUOUS
	}

	private static Kind kind(SearchOutcome outcome) {
		return switch (outcome) {
			case SearchOutcome.Found ignored -> Kind.FOUND;
			case SearchOutcome.Nothing ignored -> Kind.NOTHING;
			case SearchOutcome.Ambiguous ignored -> Kind.AMBIGUOUS;
		};
	}
}
