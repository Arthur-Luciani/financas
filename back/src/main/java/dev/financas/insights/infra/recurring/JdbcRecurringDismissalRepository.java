package dev.financas.insights.infra.recurring;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.insights.application.recurring.RecurringDismissalRepository;

/** Os grupos dispensados, na tabela {@code recurring_dismissed}. */
@Repository
public class JdbcRecurringDismissalRepository implements RecurringDismissalRepository {

	private final JdbcClient jdbc;

	private final Clock clock;

	public JdbcRecurringDismissalRepository(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	public Set<String> findAll() {
		return new LinkedHashSet<>(
				jdbc.sql("SELECT group_key FROM recurring_dismissed ORDER BY group_key").query(String.class).list());
	}

	@Override
	public void add(String groupKey) {
		jdbc.sql("INSERT OR IGNORE INTO recurring_dismissed (group_key, dismissed_at) VALUES (:key, :at)")
			.param("key", groupKey)
			.param("at", Instant.now(clock).truncatedTo(ChronoUnit.SECONDS).toString())
			.update();
	}

	@Override
	public void remove(String groupKey) {
		jdbc.sql("DELETE FROM recurring_dismissed WHERE group_key = :key").param("key", groupKey).update();
	}
}
