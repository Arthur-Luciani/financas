package dev.financas.infra.rule;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.application.rule.DismissedSuggestionRepository;

/** Implementacao do port {@link DismissedSuggestionRepository}: uma lista de assinaturas. */
@Repository
class DismissedSuggestionRepositoryImpl implements DismissedSuggestionRepository {

	private final JdbcClient jdbc;

	DismissedSuggestionRepositoryImpl(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<String> findAll() {
		return new HashSet<>(jdbc.sql("SELECT signature FROM rule_suggestion_dismissed").query(String.class).list());
	}

	@Override
	public void add(String signature) {
		jdbc.sql("INSERT OR IGNORE INTO rule_suggestion_dismissed (signature, created_at) VALUES (:s, :now)")
			.param("s", signature)
			.param("now", Instant.now().toString())
			.update();
	}
}
