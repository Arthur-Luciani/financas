package dev.financas.boot.infra.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.application.migration.MigrateFromV0UseCase;
import dev.financas.boot.infra.config.CofreDataProperties;
import dev.financas.boot.support.V0Fixture;
import dev.financas.sources.web.SourcesFlowTest;
import tools.jackson.databind.JsonNode;

/**
 * A migração do app antigo (R7, ADR-0022): o Pluggy já sincronizou, o usuário já tinha criado a
 * categoria "Mercado" e o favorecido da padaria no Cofre, e roda a migração pela linha de comando. O
 * cadastro antigo entra numa alteração só, o Cofre reclassifica as transações com ele, nenhuma decisão do
 * PDF migra, e a alteração se desfaz inteira.
 */
class MigrateFromV0FlowTest extends SourcesFlowTest {

	@TempDir
	static Path v0Dir;

	@Autowired
	private MigrateFromV0UseCase migration;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private CofreDataProperties properties;

	@Autowired
	private Clock clock;

	@Autowired
	private ConfigurableApplicationContext context;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void theOldRegistryIsMigratedInOneChangeSetThatCanBeUndone() throws Exception {
		long checking = checkingAccount(syncedConnection());
		long mercado = category("Mercado");
		long padaria = api().post(Map.of("name", "PADARIA PAO DOURADO"), "/api/payees").ok().get("payee").get("id").asLong();
		Path v0Db = V0Fixture.copyTo(v0Dir);

		MigrateFromV0Runner.Report report = runner(v0Db).migrate();

		// o relatório, ao lado do banco, e o backup de antes
		assertThat(report.file().getParent()).isEqualTo(databaseFile().getParent());
		assertThat(Files.readString(report.file())).isEqualTo(report.text());
		assertThat(report.text()).contains("""
				Migrado
				- Categorias: 15 criadas, 1 reaproveitada, 3 arquivadas
				- Favorecidos: 7 criados, 1 reaproveitado, com 5 nomes do Pluggy aprendidos
				- Regras: 9
				- Recorrentes ignorados: 4
				""")
			.contains("- Favorecido Padaria: já existia no Cofre como Padaria Pao Dourado; o cadastro de lá ficou como "
					+ "estava")
			.contains("- Regra 5 (TARIFA): só dava a categoria \"Não é gasto\", que não existe mais, a uma saída")
			.contains("- Categoria Transferências: é subcategoria de \"Não é gasto\", que não existe mais")
			.contains("- Favorecido FULANO POUPANCA: a categoria padrão era \"Não é gasto\", que não existe mais; "
					+ "ficou sem categoria padrão")
			.contains("- Recorrente ignorado payee:99: o favorecido ou a regra dele não foi migrado")
			.contains("- Regra 4: a categoria \"Não é gasto\" virou \"Receitas\"")
			.contains("- Regra 7 (Xyz): perdeu a categoria \"Não é gasto\" (só vale para entradas)")
			.contains("- Favorecido EMPRESA EXEMPLO: a categoria padrão era \"Não é gasto\", que não existe mais; "
					+ "ficou sem categoria padrão")
			.contains("Transações do PDF sem par no Pluggy (1, só informativo: os nomes delas não foram aprendidos)\n"
					+ "- 25/09/2026  -149,37  SEC FAZENDA: nenhum lançamento com esse valor até 3 dias de distância");
		try (var backups = Files.list(databaseFile().getParent().resolve("backups").resolve("migracao-v0"))) {
			assertThat(backups.map(p -> p.getFileName().toString())).anyMatch(name -> name.endsWith("-antes-migracao-v0.db"));
		}

		// categorias: a "Mercado" do Cofre reaproveitada, a ordem e a árvore de antes, as arquivadas
		List<JsonNode> accounts = list(api().get("/api/accounts?includeArchived=true").ok());
		assertThat(expenseTopLevel(accounts)).containsExactly("Mercado", "Restaurantes e lanches", "Transporte", "Lazer",
				"Moradia e contas", "Hobbies", "Compras", "Saúde", "Pessoas", "Outros", "Antigos");
		assertThat(childrenOf(accounts, "Transporte")).containsExactly("Aplicativos", "Combustível");
		assertThat(account(accounts, "Mercado").get("id").asLong()).isEqualTo(mercado);
		assertThat(accounts).filteredOn(a -> a.get("archived").asBoolean())
			.extracting(a -> a.get("name").asString())
			.containsExactlyInAnyOrder("Antigos", "Coisas antigas", "Cinema");
		assertThat(accounts).noneMatch(a -> a.get("name").asString().equals("Não é gasto"));

		// favorecidos: nomes do PDF e os aprendidos do Pluggy, apelido, a conta (o "sou eu" é a regra para uma conta sua)
		List<JsonNode> payees = list(api().get("/api/payees?limit=200").ok()).stream().filter(p -> !p.get("id").isNull()).toList();
		assertThat(payees).hasSize(8);
		assertThat(names(payee(payees, "Mercado do bairro"))).containsExactly("MERCADO BOM PRECO");
		assertThat(ruleAccountOf(payee(payees, "Mercado do bairro"))).isEqualTo(mercado);
		assertThat(names(payeeNamed(payees, "LANCH EXEMPLO"))).containsExactlyInAnyOrder("LANCH EXEMPLO",
				"LANCHONETE EX", "LANCHONETE EXEMPLO LTDA");
		assertThat(names(payeeNamed(payees, "TRANSP EXEMPLO"))).contains("TRANSPORTE EXEMPLO TECNOLOGIA LTDA");
		assertThat(names(payeeNamed(payees, "EMPRESA EXEMPLO"))).contains("EMPRESA EXEMPLO LTDA");
		assertThat(ruleAccountOf(payeeNamed(payees, "EMPRESA EXEMPLO"))).isNull();
		JsonNode self = payeeNamed(payees, "JOAO S EXEMPLO");
		// o "sou eu" do app antigo virou a regra do favorecido para "Contas próprias não acompanhadas"
		assertThat(ruleAccountOf(self)).isEqualTo(systemAccount(list(api().get("/api/accounts").ok()), "OWN_UNTRACKED"));
		assertThat(names(self)).contains("JOAO DA SILVA EXEMPLO");
		// o favorecido que o Cofre já tinha é reaproveitado: ganha o nome do Pluggy, o cadastro fica
		JsonNode padariaNow = payees.stream().filter(p -> p.get("id").asLong() == padaria).findFirst().orElseThrow();
		assertThat(padariaNow.get("nickname").isNull()).isTrue();
		assertThat(names(padariaNow)).containsExactlyInAnyOrder("PADARIA PAO DOURADO", "PADARIA PAO DOURADO LTDA");

		// regras: na ordem efetiva (mais condições primeiro, a de antes desempata, ADR-0036), com os meios no
		// lugar dos tipos; a categoria padrão e o "sou eu" dos favorecidos também são regras, sem direção, no fim
		// (as quatro categorias e a conta própria do "sou eu", com 1 condição)
		List<JsonNode> rules = list(api().get("/api/rules?limit=200").ok()).stream().map(entry -> entry.get("rule")).toList();
		assertThat(rules).extracting(rule -> rule.path("title").asString(rule.path("counterpartyText").asString("")))
			.containsExactly("FAZENDA", "Lanche da tarde", "Pix do começo do mês", "", "Xyz", "", "Uber", "LOJA VELHA",
					"PIX MARKETPLACE", "", "", "", "", "");
		assertThat(list(rules.get(0).get("channels"))).extracting(JsonNode::asString).containsExactly("BOLETO");
		assertThat(rules.get(0).get("direction").asString()).isEqualTo("OUT");
		assertThat(list(rules.get(2).get("channels"))).extracting(JsonNode::asString).containsExactly("PIX");
		assertThat(rules.get(2).get("direction").isNull()).isTrue();
		assertThat(rules.get(3).get("counterAccountId").asLong()).isEqualTo(systemAccount(accounts, "INCOME"));
		assertThat(rules.get(4).get("counterAccountId").isNull()).isTrue();
		assertThat(rules.get(5).get("payeeId").asLong()).isEqualTo(padaria);
		// o "sou eu": uma regra sem direção do favorecido para "Contas próprias não acompanhadas"
		assertThat(rules.subList(9, 14)).filteredOn(rule -> rule.get("payeeId").asLong() == self.get("id").asLong())
			.singleElement()
			.satisfies(rule -> assertThat(rule.get("direction").isNull()).isTrue());
		assertThat(rules.subList(9, 14)).allSatisfy(rule -> {
			assertThat(rule.get("direction").isNull()).isTrue();
			assertThat(rule.get("payeeId").isNull()).isFalse();
			assertThat(rule.get("counterAccountId").isNull()).isFalse();
		});
		assertThat(rules.get(6).get("enabled").asBoolean()).isFalse();
		assertThat(rules.get(7).get("counterAccountId").asLong()).isEqualTo(account(accounts, "Coisas antigas").get("id").asLong());

		// recorrentes ignorados com os ids novos
		long transp = payeeNamed(payees, "TRANSP EXEMPLO").get("id").asLong();
		assertThat(jdbc.sql("SELECT group_key FROM recurring_dismissed").query(String.class).list())
			.containsExactlyInAnyOrder("payee:" + transp, "payee:" + padaria, "rule:" + rules.get(1).get("id").asLong(),
					"key:NETFLIX COM");

		// as transações do Pluggy reclassificadas pelo cadastro migrado; nenhuma decisão do PDF
		assertThat(counter(checking, 3)).isEqualTo(mercado);
		assertThat(counter(checking, 6)).isEqualTo(account(accounts, "Aplicativos").get("id").asLong());
		assertThat(transactionOf(checking, 6).get("source").asString()).isEqualTo("RULE");
		assertThat(transactionOf(checking, 6).get("title").isNull()).isTrue();
		assertThat(counter(checking, 5)).isEqualTo(systemAccount(accounts, "OWN_UNTRACKED"));
		assertThat(counter(checking, 10)).isEqualTo(account(accounts, "Moradia e contas").get("id").asLong());
		assertThat(counter(checking, 2)).isEqualTo(systemAccount(accounts, "INCOME"));
		assertThat(counter(checking, 7)).isEqualTo(account(accounts, "Pessoas").get("id").asLong());
		assertThat(counter(checking, 11)).isEqualTo(account(accounts, "Restaurantes e lanches").get("id").asLong());
		assertThat(counter(checking, 4)).isEqualTo(account(accounts, "Restaurantes e lanches").get("id").asLong());
		assertThat(transactions(checking)).noneMatch(tx -> tx.path("source").asString("").equals("MANUAL"));

		// rodar de novo é recusado
		assertThatThrownBy(() -> migration.migrate(v0Db)).isInstanceOf(IllegalStateException.class)
			.hasMessage("O app antigo já foi migrado. Para migrar de novo, desfaça a migração na Atividade.");

		// a migração é uma alteração só, que se desfaz inteira
		JsonNode changeSet = list(api().get("/api/history").ok().get("changeSets")).getFirst();
		assertThat(changeSet.get("cause").asString()).isEqualTo("MIGRATION");
		assertThat(changeSet.get("summary").asString()).isEqualTo("Migração do app antigo");
		List<JsonNode> accountsBefore = list(api().get("/api/accounts?includeArchived=true").ok());
		List<JsonNode> rulesBefore = list(api().get("/api/rules?limit=200").ok());
		long undo = api().post(null, "/api/history/{id}/undo", changeSet.get("id").asLong()).ok().get("changeSetId").asLong();

		List<JsonNode> after = list(api().get("/api/accounts?includeArchived=true").ok());
		assertThat(expenseTopLevel(after)).containsExactly("Mercado");
		assertThat(list(api().get("/api/payees?limit=200").ok())).filteredOn(p -> !p.get("id").isNull())
			.extracting(p -> p.get("id").asLong())
			.containsExactly(padaria);
		assertThat(list(api().get("/api/rules?limit=200").ok())).isEmpty();
		assertThat(counterSystem(checking, 6)).isEqualTo("SUSPENSE");

		// refazer a migração restaura contas, favorecidos e regras, na ordem das dependências
		long redo = api().post(null, "/api/history/{id}/undo", undo).ok().get("changeSetId").asLong();
		assertThat(list(api().get("/api/accounts?includeArchived=true").ok())).hasSameSizeAs(accountsBefore);
		assertThat(list(api().get("/api/rules?limit=200").ok())).hasSameSizeAs(rulesBefore);
		api().post(null, "/api/history/{id}/undo", redo).ok();

		// desfeita, a migração pode rodar de novo
		assertThat(migration.migrate(v0Db).report().rules()).isEqualTo(9);
	}

	private long syncedConnection() {
		long connectionId = connect();
		sync(connectionId);
		return connectionId;
	}

	private MigrateFromV0Runner runner(Path v0Db) {
		return new MigrateFromV0Runner(migration, dataSource, properties, clock, context, v0Db.toString(), false);
	}

	private long counter(long accountId, int n) {
		return counterEntry(accountId, n).get("accountId").asLong();
	}

	private String counterSystem(long accountId, int n) {
		return counterEntry(accountId, n).path("accountSystem").asString("");
	}

	private JsonNode counterEntry(long accountId, int n) {
		return list(transactionOf(accountId, n).get("entries")).stream()
			.filter(entry -> entry.get("role").asString().equals("COUNTER"))
			.findFirst()
			.orElseThrow();
	}

	private static List<String> expenseTopLevel(List<JsonNode> accounts) {
		return accounts.stream()
			.filter(a -> a.get("klass").asString().equals("EXPENSE") && a.get("parentId").isNull())
			.map(a -> a.get("name").asString())
			.toList();
	}

	private static List<String> childrenOf(List<JsonNode> accounts, String parent) {
		long parentId = account(accounts, parent).get("id").asLong();
		return accounts.stream()
			.filter(a -> !a.get("parentId").isNull() && a.get("parentId").asLong() == parentId)
			.map(a -> a.get("name").asString())
			.toList();
	}

	private static JsonNode account(List<JsonNode> accounts, String name) {
		return accounts.stream().filter(a -> a.get("name").asString().equals(name)).findFirst().orElseThrow();
	}

	private static long systemAccount(List<JsonNode> accounts, String system) {
		return accounts.stream()
			.filter(a -> a.path("system").asString("").equals(system))
			.findFirst()
			.orElseThrow()
			.get("id")
			.asLong();
	}

	private static JsonNode payee(List<JsonNode> payees, String nickname) {
		return payees.stream().filter(p -> nickname.equals(p.path("nickname").asString(null))).findFirst().orElseThrow();
	}

	private static JsonNode payeeNamed(List<JsonNode> payees, String name) {
		return payees.stream().filter(p -> names(p).contains(name)).findFirst().orElseThrow();
	}

	private static List<String> names(JsonNode payee) {
		return list(payee.get("identifiers")).stream()
			.filter(identifier -> identifier.get("kind").asString().equals("NAME"))
			.map(identifier -> identifier.get("value").asString())
			.toList();
	}

	/** A conta da regra do favorecido sem direção (a categoria dele é uma regra, ADR-0036); nula sem ela. */
	private Long ruleAccountOf(JsonNode payee) {
		return list(api().get("/api/rules?limit=200").ok()).stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> !rule.get("payeeId").isNull() && rule.get("payeeId").asLong() == payee.get("id").asLong()
					&& rule.get("direction").isNull())
			.map(rule -> rule.get("counterAccountId"))
			.filter(account -> !account.isNull())
			.map(JsonNode::asLong)
			.findFirst()
			.orElse(null);
	}
}
