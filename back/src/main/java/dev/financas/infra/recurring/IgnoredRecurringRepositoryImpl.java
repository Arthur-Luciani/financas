package dev.financas.infra.recurring;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.application.recurring.IgnoredRecurringRepository;

/**
 * Implementacao do port {@link IgnoredRecurringRepository} com {@link JdbcClient}: a
 * tabela e so uma lista de chaves (PK texto), sem agregado - Spring Data JDBC trataria o
 * save de um id ja preenchido como update.
 */
@Repository
class IgnoredRecurringRepositoryImpl implements IgnoredRecurringRepository {

	private final JdbcClient jdbc;

	IgnoredRecurringRepositoryImpl(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<String> findAll() {
		return new HashSet<>(jdbc.sql("SELECT group_key FROM recurring_ignored").query(String.class).list());
	}

	@Override
	public void add(String groupKey) {
		jdbc.sql("INSERT OR IGNORE INTO recurring_ignored (group_key, created_at) VALUES (:key, :now)")
			.param("key", groupKey)
			.param("now", DateTimeFormatter.ISO_INSTANT.format(Instant.now()))
			.update();
	}

	@Override
	public void remove(String groupKey) {
		jdbc.sql("DELETE FROM recurring_ignored WHERE group_key = :key").param("key", groupKey).update();
	}
}
