package dev.financas.boot.web.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;

import dev.financas.boot.support.FlowTest;

/**
 * O Cofre sobe com a sua configuração e as suas migrações ({@code cofre.yml}, {@code db/cofre}) e
 * diz que está de pé, com a versão e a memória em uso.
 */
class HealthFlowTest extends FlowTest {

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ObjectProvider<BuildProperties> build;

	@Test
	void answersOkWithTheVersionAndTheSchema() {
		Map<String, Object> health = client().get()
			.uri("/api/health")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(health).containsEntry("status", "ok").containsEntry("db", "27");
		// do build do Maven; rodando da IDE sem o build-info, "dev"
		BuildProperties properties = build.getIfAvailable();
		assertThat(health).containsEntry("version", properties == null ? "dev" : properties.getVersion());
	}

	@Test
	void tellsTheMemoryInUse() {
		Map<String, Object> health = client().get()
			.uri("/api/health")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		// o que um hub do Domus leria (ADR-0025, item 11): heap e não heap em uso, em MB
		assertThat(health.get("memoryMb")).isInstanceOf(Integer.class);
		assertThat((Integer) health.get("memoryMb")).isPositive();
	}

	@Test
	void isNotADemoOutsideTheDemoProfile() {
		Map<String, Object> health = client().get()
			.uri("/api/health")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(health).containsEntry("demo", false);
	}

	@Test
	void usesItsOwnDatabaseAndMigrations() {
		List<String> tables = jdbc.queryForList(
				"SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
				String.class);
		List<String> migrations = jdbc.queryForList("SELECT script FROM flyway_schema_history ORDER BY installed_rank",
				String.class);

		assertThat(tables).containsExactly("account", "aggregate_change", "balance_assertion", "change_set", "company", "entry", "event_publication",
				"flyway_schema_history", "join_suggestion_dismissed", "ledger_transaction", "one_time_task", "order_search", "payee", "payee_identifier", "payee_merge_dismissed",
				"recurring_dismissed", "review_mark", "rule", "rule_suggestion_dismissed", "source_account", "source_connection", "source_record",
				"transaction_resolution");
		assertThat(migrations).containsExactly("V1__baseline.sql", "V2__livro.sql", "V3__historico.sql",
				"V4__classificacao.sql", "V5__fontes.sql", "V6__leituras.sql", "V7__datas_do_cadastro.sql",
				"V8__marca_de_revisao.sql", "V9__padrao_e_sou_eu_viram_regras.sql", "V10__favorecido_sem_padrao_e_sou_eu.sql",
				"V11__marca_de_revisao_por_regra.sql", "V12__consulta_de_cnpj.sql", "V13__pedidos_do_email.sql", "V14__nome_do_pedido_aplicado.sql", "V15__layout_dos_emails.sql", "V16__pedidos_pelo_modelo.sql", "V17__eventos_de_dominio.sql", "V18__tipo_da_ultima_falha.sql", "V19__origem_do_nome_do_favorecido.sql", "V20__ficha_do_favorecido.sql", "V21__alteracao.sql", "V22__favorecido_da_resolucao.sql",
				"V23__regras_da_resolucao.sql", "V24__fatos_por_nome_e_por_valor.sql", "V25__documento_do_fato.sql",
				"V26__chave_da_contraparte_na_resolucao.sql", "V27__juntar_por_consulta.sql");
		String file = jdbc.queryForObject("PRAGMA database_list", (rs, i) -> rs.getString("file"));
		assertThat(file).isEqualTo(databaseFile().toString());
	}
}
