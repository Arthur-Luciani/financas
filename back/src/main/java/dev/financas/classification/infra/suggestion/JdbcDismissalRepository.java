package dev.financas.classification.infra.suggestion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.infra.Chunks;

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
	public Set<String> find(Kind kind, Collection<String> signatures) {
		Set<String> found = new LinkedHashSet<>();
		for (List<String> chunk : Chunks.of(new LinkedHashSet<>(signatures))) {
			found.addAll(jdbc.sql("SELECT signature FROM " + table(kind) + " WHERE signature IN (:signatures)"
					+ " ORDER BY signature")
				.param("signatures", chunk)
				.query(String.class)
				.list());
		}
		return found;
	}

	@Override
	public Set<String> findStartingWith(Kind kind, Collection<String> prefixes) {
		Set<String> found = new LinkedHashSet<>();
		for (List<String> chunk : Chunks.of(new LinkedHashSet<>(prefixes), Chunks.SIZE / 2)) {
			// cada prefixo é o intervalo [prefixo, o texto seguinte) pela chave primária, sem varrer a tabela
			List<String> ranges = new ArrayList<>();
			List<String> bounds = new ArrayList<>();
			for (String prefix : chunk) {
				ranges.add("(signature >= ? AND signature < ?)");
				bounds.add(prefix);
				bounds.add(next(prefix));
			}
			found.addAll(jdbc.sql("SELECT signature FROM " + table(kind) + " WHERE " + String.join(" OR ", ranges)
					+ " ORDER BY signature")
				.params(bounds)
				.query(String.class)
				.list());
		}
		return found;
	}

	/**
	 * O primeiro texto depois de todos os que começam por {@code prefix} (na comparação binária do SQLite). O prefixo
	 * termina num caractere ASCII antes do último (as assinaturas terminam o prefixo em {@code :}).
	 */
	static String next(String prefix) {
		char last = prefix.isEmpty() ? 0 : prefix.charAt(prefix.length() - 1);
		if (last == 0 || last >= 0x7F) {
			throw new IllegalArgumentException("O prefixo precisa terminar num caractere ASCII: " + prefix);
		}
		return prefix.substring(0, prefix.length() - 1) + (char) (last + 1);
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
