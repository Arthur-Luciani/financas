package dev.financas.boot.web.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;

import dev.financas.boot.support.FlowTest;

/**
 * O app novo sobe com a configuração e as migrações próprias ({@code cofre.yml}, {@code db/cofre}),
 * sem herdar nada do app atual, e diz que está de pé.
 */
class HealthFlowTest extends FlowTest {

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void answersOkWithTheVersionAndTheSchema() {
		Map<String, Object> health = client().get()
			.uri("/api/health")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(health).containsEntry("status", "ok").containsEntry("db", "1");
		assertThat((String) health.get("version")).matches("\\d+\\.\\d+\\.\\d+");
	}

	@Test
	void usesItsOwnDatabaseAndMigrations() {
		List<String> tables = jdbc.queryForList(
				"SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
				String.class);
		List<String> migrations = jdbc.queryForList("SELECT script FROM flyway_schema_history ORDER BY installed_rank",
				String.class);

		assertThat(tables).containsExactly("flyway_schema_history");
		assertThat(migrations).containsExactly("V1__baseline.sql");
		String file = jdbc.queryForObject("PRAGMA database_list", (rs, i) -> rs.getString("file"));
		assertThat(file).isEqualTo(databaseFile().toString());
	}
}
