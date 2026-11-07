package dev.financas.classification.infra.suggestion;

import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.suggestion.DismissalRepository;

/** As sugestões dispensadas, uma tabela por tipo. */
@Repository
public class JdbcDismissalRepository implements DismissalRepository {

	private final JdbcClient jdbc;

	public JdbcDismissalRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<String> findAll(Kind kind) {
		return new LinkedHashSet<>(
				jdbc.sql("SELECT signature FROM " + table(kind) + " ORDER BY signature").query(String.class).list());
	}

	@Override
	public void add(Kind kind, String signature) {
		jdbc.sql("INSERT OR IGNORE INTO " + table(kind) + " (signature) VALUES (:signature)")
			.param("signature", signature)
			.update();
	}

	private static String table(Kind kind) {
		return switch (kind) {
			case RULE -> "rule_suggestion_dismissed";
			case JOIN -> "join_suggestion_dismissed";
			case MERGE -> "payee_merge_dismissed";
		};
	}
}
