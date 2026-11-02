package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.classification.domain.order.SearchOutcome;

/** Os resultados da busca de pedidos, na tabela {@code order_search}. */
@Repository
public class JdbcOrderSearchRepository implements OrderSearchRepository {

	private final JdbcClient jdbc;

	private final JsonMapper json;

	public JdbcOrderSearchRepository(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	@Override
	public Set<Long> searched() {
		return new HashSet<>(jdbc.sql("SELECT transaction_id FROM order_search").query(Long.class).list());
	}

	@Override
	public List<Stored> found() {
		return stored("");
	}

	@Override
	public List<Stored> unnamed() {
		return stored(" AND named_at IS NULL");
	}

	private List<Stored> stored(String and) {
		return jdbc.sql("""
				SELECT transaction_id, store, order_number, order_date, total, installment, items, translator, message_id, layout
				FROM order_search WHERE result = 'FOUND'""" + and).query((rs, i) -> {
			String installment = rs.getString("installment");
			Order order = new Order(rs.getString("store"), rs.getString("order_number"),
					LocalDate.parse(rs.getString("order_date")), new BigDecimal(rs.getString("total")),
					installment == null ? null : new BigDecimal(installment),
					Arrays.asList(json.readValue(rs.getString("items"), String[].class)));
			return new Stored(rs.getLong("transaction_id"),
					new ReadOrder(order, rs.getString("translator"), rs.getString("message_id"),
							rs.getString("layout")));
		}).list();
	}

	@Override
	public void markNamed(Collection<Long> transactionIds, Instant at) {
		for (Long id : transactionIds) {
			jdbc.sql("UPDATE order_search SET named_at = :at WHERE transaction_id = :id")
				.param("at", at.toString())
				.param("id", id)
				.update();
		}
	}

	@Override
	public List<Row> all() {
		return jdbc.sql("SELECT transaction_id, result, translator FROM order_search")
			.query((rs, i) -> new Row(rs.getLong("transaction_id"), Kind.valueOf(rs.getString("result")),
					rs.getString("translator")))
			.list();
	}

	@Override
	public void save(long transactionId, SearchOutcome outcome, Instant at) {
		ReadOrder read = outcome instanceof SearchOutcome.Found found ? found.read() : null;
		Order order = read == null ? null : read.order();
		jdbc.sql("""
				INSERT INTO order_search (transaction_id, result, store, order_number, order_date, total, installment,
					items, translator, message_id, layout, searched_at)
				VALUES (:tx, :result, :store, :number, :date, :total, :installment, :items, :translator, :message, :layout, :at)
				ON CONFLICT (transaction_id) DO UPDATE SET result = excluded.result, store = excluded.store,
					order_number = excluded.order_number, order_date = excluded.order_date, total = excluded.total,
					installment = excluded.installment, items = excluded.items, translator = excluded.translator,
					message_id = excluded.message_id, layout = excluded.layout, searched_at = excluded.searched_at""")
			.param("tx", transactionId)
			.param("result", kind(outcome).name())
			.param("store", order == null ? null : order.store())
			.param("number", order == null ? null : order.number())
			.param("date", order == null ? null : order.date().toString())
			.param("total", order == null ? null : order.total().toPlainString())
			.param("installment", order == null || order.installment() == null ? null
					: order.installment().toPlainString())
			.param("items", order == null ? null : json.writeValueAsString(order.items()))
			.param("translator", read == null ? null : read.translator())
			.param("message", read == null ? null : read.messageId())
			.param("layout", read == null ? null : read.layout())
			.param("at", at.toString())
			.update();
	}

	private static Kind kind(SearchOutcome outcome) {
		return switch (outcome) {
			case SearchOutcome.Found ignored -> Kind.FOUND;
			case SearchOutcome.Nothing ignored -> Kind.NOTHING;
			case SearchOutcome.Ambiguous ignored -> Kind.AMBIGUOUS;
		};
	}
}
