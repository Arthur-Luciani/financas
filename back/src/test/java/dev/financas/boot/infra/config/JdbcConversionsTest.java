package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.annotation.Id;
import org.springframework.data.jdbc.core.JdbcAggregateTemplate;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;
import org.springframework.jdbc.core.JdbcTemplate;

import dev.financas.boot.support.FlowTest;

/**
 * Ida e volta pelo Spring Data JDBC no SQLite, com uma entidade e uma tabela só deste teste:
 * dinheiro em {@code TEXT} decimal com escala 2, datas ISO, boolean 0/1, enum pelo nome, e
 * agregado com filhos apagado sem {@code FOR UPDATE}.
 */
class JdbcConversionsTest extends FlowTest {

	@Autowired
	private JdbcAggregateTemplate aggregates;

	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void tables() {
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS conversion_sample (
				    id INTEGER PRIMARY KEY AUTOINCREMENT,
				    amount TEXT NOT NULL, day TEXT NOT NULL, period TEXT NOT NULL, at TEXT NOT NULL,
				    flag INTEGER NOT NULL, kind TEXT NOT NULL)""");
		jdbc.execute("""
				CREATE TABLE IF NOT EXISTS conversion_sample_line (
				    sample_id INTEGER NOT NULL REFERENCES conversion_sample (id),
				    position INTEGER NOT NULL, text TEXT NOT NULL)""");
	}

	@Test
	void roundTripsEveryTypeAsPredictableText() {
		Sample saved = aggregates.insert(new Sample(null, new BigDecimal("14250.50"), LocalDate.of(2026, 10, 9),
				YearMonth.of(2026, 10), Instant.parse("2026-10-09T17:30:00Z"), true, Kind.EXPENSE,
				List.of(new Line("a"), new Line("b"))));

		Sample read = aggregates.findById(saved.id(), Sample.class);
		assertThat(read).isEqualTo(saved);
		assertThat(read.amount()).isEqualTo(new BigDecimal("14250.50")).hasScaleOf(2);

		Map<String, Object> raw = jdbc.queryForMap(
				"SELECT amount, typeof(amount) AS amount_type, day, period, at, flag, typeof(flag) AS flag_type, kind"
						+ " FROM conversion_sample WHERE id = ?",
				saved.id());
		assertThat(raw).containsEntry("amount", "14250.50")
			.containsEntry("amount_type", "text")
			.containsEntry("day", "2026-10-09")
			.containsEntry("period", "2026-10")
			.containsEntry("at", "2026-10-09T17:30:00.000000000Z")
			.containsEntry("flag", 1)
			.containsEntry("flag_type", "integer")
			.containsEntry("kind", "EXPENSE");
	}

	@Test
	void deletesAnAggregateWithChildren() {
		Sample saved = aggregates.insert(new Sample(null, BigDecimal.TEN.setScale(2), LocalDate.of(2026, 10, 9),
				YearMonth.of(2026, 10), Instant.parse("2026-10-09T17:30:00Z"), false, Kind.INCOME,
				List.of(new Line("c"))));

		aggregates.deleteById(saved.id(), Sample.class);

		assertThat(aggregates.findById(saved.id(), Sample.class)).isNull();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM conversion_sample_line WHERE sample_id = ?", Integer.class,
				saved.id()))
			.isZero();
	}

	enum Kind {
		EXPENSE, INCOME
	}

	@Table("conversion_sample")
	record Sample(@Id Long id, BigDecimal amount, LocalDate day, YearMonth period, Instant at, boolean flag, Kind kind,
			@MappedCollection(idColumn = "sample_id", keyColumn = "position") List<Line> lines) {
	}

	@Table("conversion_sample_line")
	record Line(String text) {
	}
}
