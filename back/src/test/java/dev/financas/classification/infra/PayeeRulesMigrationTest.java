package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;

/**
 * A V9 (ADR-0036, itens 2, 3 e 7): a categoria padrão e o "sou eu" dos favorecidos de um banco já usado viram
 * as regras que o {@link PayeeRules} reconhece como do favorecido, abaixo das que existiam e com as datas do favorecido.
 */
class PayeeRulesMigrationTest {

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private SQLiteDataSource dataSource;

	@BeforeEach
	void setUp() {
		SQLiteConfig config = new SQLiteConfig();
		config.enforceForeignKeys(true);
		dataSource = new SQLiteDataSource(config);
		dataSource.setUrl("jdbc:sqlite:" + dir.resolve("cofre.db"));
		jdbc = JdbcClient.create(dataSource);
		flyway("8").migrate();
	}

	private Flyway flyway(String target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/cofre").target(target).load();
	}

	private long account(String name, String klass, String type) {
		jdbc.sql("INSERT INTO account (name, klass, type, position) VALUES (:n, :k, :t, 0)")
			.param("n", name)
			.param("k", klass)
			.param("t", type)
			.update();
		return jdbc.sql("SELECT id FROM account WHERE name = :n").param("n", name).query(Long.class).single();
	}

	private long payee(String name, Long defaultAccount, boolean self, String created, String updated) {
		jdbc.sql("INSERT INTO payee (nickname, default_account_id, self, created_at, updated_at) VALUES (:n, :a, :s, :c, :u)")
			.param("n", name)
			.param("a", defaultAccount)
			.param("s", self ? 1 : 0)
			.param("c", created)
			.param("u", updated)
			.update();
		long id = jdbc.sql("SELECT id FROM payee WHERE nickname = :n").param("n", name).query(Long.class).single();
		jdbc.sql("INSERT INTO payee_identifier (kind, value, payee_id) VALUES ('NAME', :v, :p)")
			.param("v", name.toUpperCase(java.util.Locale.ROOT))
			.param("p", id)
			.update();
		return id;
	}

	@Test
	void theDefaultAndSelfBecomeTheRulesThePayeeRulesAsk() throws SQLException {
		long mercado = account("Mercado", "EXPENSE", "CATEGORY");
		long poupanca = account("Poupança", "ASSET", "SAVINGS");
		long existing = payee("Primor", null, false, null, null);
		jdbc.sql("INSERT INTO rule (priority, payee_id, title) VALUES (7, :p, 'Compras')").param("p", existing).update();
		long comPadrao = payee("Beltrano", mercado, false, "2026-10-01T10:00:00Z", "2026-10-05T10:00:00Z");
		long semNada = payee("Fulano", null, false, null, null);
		long souEu = payee("Joaquim", null, true, "2026-10-02T10:00:00Z", "2026-10-02T10:00:00Z");
		long souEuComConta = payee("Aurora", poupanca, true, null, "2026-10-03T10:00:00Z");

		flyway("9").migrate();

		JdbcRuleRepository rules = new JdbcRuleRepository(jdbc);
		JdbcPayeeRepository payees = new JdbcPayeeRepository(jdbc);
		long proprias = jdbc.sql("SELECT id FROM account WHERE system_code = 'OWN_UNTRACKED'")
			.query(Long.class)
			.single();
		List<Rule> all = rules.findAll();
		// a regra que já existia fica onde estava, e as novas vêm depois, por favorecido
		assertThat(all.getFirst().priority()).isEqualTo(7);
		List<Rule> created = all.stream().filter(rule -> rule.priority() > 7).toList();
		assertThat(created).extracting(Rule::priority).containsExactly(8, 9, 10, 11, 12);

		// o que a V9 pede, escrito aqui porque o Payee não guarda mais a conta padrão nem o "sou eu"
		List<Rule> expected = List.of(PayeeRules.rule(comPadrao, null, mercado),
				PayeeRules.rule(souEu, Direction.OUT, proprias), PayeeRules.rule(souEu, Direction.IN, proprias),
				PayeeRules.rule(souEuComConta, Direction.OUT, poupanca),
				PayeeRules.rule(souEuComConta, Direction.IN, poupanca));
		assertThat(payees.findAll()).hasSize(5);
		assertThat(created).hasSameSizeAs(expected);
		for (Rule rule : expected) {
			assertThat(created).anySatisfy(found -> assertThat(found.decidesTheSameAs(rule)).isTrue());
		}
		assertThat(created).extracting(rule -> rule.when().payeeId())
			.containsExactly(comPadrao, souEu, souEu, souEuComConta, souEuComConta);
		assertThat(created).noneMatch(rule -> rule.when().payeeId().equals(semNada));
		assertThat(created).allSatisfy(rule -> assertThat(PayeeRules.isOf(rule, rule.when().payeeId())).isTrue());
		assertThat(created).extracting(rule -> rule.when().direction())
			.containsExactly(null, Direction.OUT, Direction.IN, Direction.OUT, Direction.IN);
		assertThat(created).extracting(rule -> rule.then().counterAccountId())
			.containsExactly(mercado, proprias, proprias, poupanca, poupanca);
	}

	@Test
	void theRulesTakeTheDatesOfThePayee() {
		long mercado = account("Mercado", "EXPENSE", "CATEGORY");
		payee("Beltrano", mercado, false, "2026-10-01T10:00:00Z", "2026-10-05T10:00:00Z");
		payee("Antigo", mercado, false, null, null);

		flyway("9").migrate();

		List<Map<String, Object>> dates = jdbc.sql("SELECT created_at, updated_at FROM rule ORDER BY priority")
			.query()
			.listOfRows();
		assertThat(dates).extracting(row -> row.get("created_at")).containsExactly("2026-10-01T10:00:00Z", null);
		assertThat(dates).extracting(row -> row.get("updated_at")).containsExactly("2026-10-05T10:00:00Z", null);
	}

	@Test
	void aBankWithoutDefaultsOrSelfGetsNoRule() {
		payee("Fulano", null, false, null, null);

		flyway("9").migrate();

		assertThat(jdbc.sql("SELECT COUNT(*) FROM rule").query(Long.class).single()).isZero();
	}
}
