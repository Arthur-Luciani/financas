package dev.financas.presentation.web.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.ApiTestSupport;
import dev.financas.presentation.web.WebApplication;

/**
 * Regras (ADR-0008, entrega 3, e ADR-0012), com o extrato ficticio em agosto e setembro:
 * a mesma pessoa recebe R$ 60 (o futebol) e R$ 40 (outra coisa) nos dois meses. A regra
 * de valor exato da nome e categoria so ao futebol, alcanca o outro mes, vira recorrente
 * proprio, e a revisao "quando for R$ X" se desfaz. Faixa de valor da nome ao salario.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class RuleApiIntegrationTest {

	private static final long HOBBIES = 6;
	private static final long COMPRAS = 7;

	/** Troca o Pix de 100 por dois para a mesma pessoa: 60 + 40 (o saldo nao muda). */
	private static final String AUGUST = SantanderFixture.AUGUST_2026.replace(
			"05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
			"05/08 PIX ENVIADO Pessoa Exemplo - 60,00-\nPIX ENVIADO Pessoa Exemplo - 40,00-\n");

	private static final String SEPTEMBER = AUGUST.replace("agosto/2026", "setembro/2026")
		.replace("/08", "/09")
		.replace("31/07", "31/08");

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void conditionalRulesNameAndCategorizeOnlyWhatMatches() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(AUGUST));
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(SEPTEMBER));

		long aug60 = id(find(client, "2026-08", "-60.0"));
		long aug40 = id(find(client, "2026-08", "-40.0"));

		// alcance antes de salvar: o 60 de agosto e o de setembro
		assertThat(scope(client, aug60, "?amountMin=60&amountMax=60")).isEqualTo(2);

		// "sempre que for R$ 60 para Pessoa Exemplo" -> Futebol / Hobbies
		Map<String, Object> body = new HashMap<>();
		body.put("amountMin", 60);
		body.put("amountMax", 60);
		body.put("title", "Futebol");
		body.put("categoryId", HOBBIES);
		body.put("extraordinary", false);
		assertThat(changed(client.post().uri("/api/transactions/" + aug60 + "/rule").body(body))).isEqualTo(2);

		for (String period : List.of("2026-08", "2026-09")) {
			Map<String, Object> futebol = find(client, period, "-60.0");
			assertThat(futebol.get("name")).isEqualTo("Futebol");
			assertThat(futebol.get("nameSource")).isEqualTo("RULE");
			assertThat(futebol.get("categoryId")).isEqualTo((int) HOBBIES);
			assertThat(futebol.get("categorySource")).isEqualTo("RULE");
			Map<String, Object> other = find(client, period, "-40.0");
			assertThat(other.get("name")).isEqualTo("Pessoa Exemplo");
			assertThat(other.get("categoryId")).isNull();
		}

		// a transacao diz qual regra segue; salvar de novo a partir dela edita a mesma regra
		Map<?, ?> matched = (Map<?, ?>) find(client, "2026-08", "-60.0").get("matchedRule");
		assertThat(matched.get("title")).isEqualTo("Futebol");
		assertThat(matched.get("direction")).isEqualTo("OUT");
		body.put("amountMin", 55);
		body.put("amountMax", 65);
		client.post().uri("/api/transactions/" + aug60 + "/rule").body(body).retrieve().toBodilessEntity();
		assertThat(list(entry(client), "rules")).hasSize(1);
		assertThat(((Number) list(entry(client), "rules").get(0).get("amountMin")).doubleValue()).isEqualTo(55.0);
		assertThat(find(client, "2026-08", "-40.0").get("matchedRule")).isNull();

		// o futebol vira um recorrente proprio, separado dos 40
		Map<String, Object> recurring = client.get()
			.uri("/api/recurring?period=2026-09")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		List<Map<String, Object>> items = list(recurring, "items");
		Map<String, Object> futebol = items.stream()
			.filter(i -> ((String) i.get("groupKey")).startsWith("rule:"))
			.findFirst()
			.orElseThrow();
		assertThat(futebol.get("typicalAmount")).isEqualTo(60.0);
		assertThat(futebol.get("groupKey")).isEqualTo("rule:" + matched.get("id"));
		// os 40 da mesma pessoa ficam no favorecido (cadastrado pela regra), fora do futebol
		assertThat(items).extracting(i -> i.get("groupKey")).contains("payee:" + entry(client).get("id"));

		// revisao "lembrar quando for R$ 40" com nome: os dois meses saem juntos; desfazer volta
		Map<String, Object> review = new HashMap<>(Map.of("categoryId", COMPRAS, "extraordinary", false, "scope",
				"AMOUNT", "title", "Presente"));
		Map<String, Object> decision = client.post()
			.uri("/api/review/" + aug40)
			.body(review)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat((List<?>) decision.get("transactionIds")).hasSize(2);
		assertThat(find(client, "2026-09", "-40.0").get("name")).isEqualTo("Presente");
		assertThat(list(entry(client), "rules")).hasSize(2);

		client.post().uri("/api/history/" + decision.get("batchId") + "/undo").retrieve().toBodilessEntity();
		assertThat(find(client, "2026-09", "-40.0").get("categoryId")).isNull();
		assertThat(find(client, "2026-08", "-40.0").get("name")).isEqualTo("Pessoa Exemplo");
		List<Map<String, Object>> rules = list(entry(client), "rules");
		assertThat(rules).hasSize(1);
		assertThat(rules.get(0).get("title")).isEqualTo("Futebol");
		assertThat(rules.get(0).get("matchCount")).isEqualTo(2);
		assertThat(entry(client).get("descriptions")).isEqualTo(List.of("PIX ENVIADO"));

		// tirar as regras: o futebol perde nome e categoria (volta para a revisao)
		long payee = ((Number) entry(client).get("id")).longValue();
		assertThat(changed(client.put().uri("/api/payees/" + payee + "/rules").body(List.of()))).isEqualTo(2);
		assertThat(find(client, "2026-08", "-60.0").get("categoryId")).isNull();
		assertThat(find(client, "2026-08", "-60.0").get("name")).isEqualTo("Pessoa Exemplo");

		// faixa de valor para o salario (entrada automatica: so ganha nome)
		long fulano = ((Number) client.post()
			.uri("/api/payees")
			.body(Map.of("key", "FULANO DE TAL"))
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			})
			.get("id")).longValue();
		Map<String, Object> salaryRule = new HashMap<>();
		salaryRule.put("direction", "IN");
		salaryRule.put("amountMin", 1500);
		salaryRule.put("amountMax", 2500);
		salaryRule.put("title", "Salário");
		client.put().uri("/api/payees/" + fulano + "/rules").body(List.of(salaryRule)).retrieve().toBodilessEntity();
		Map<String, Object> salary = find(client, "2026-08", "2000.0");
		assertThat(salary.get("name")).isEqualTo("Salário");
		assertThat(salary.get("categorySource")).isEqualTo("AUTO");
	}

	/**
	 * Regra global (ADR-0012): "nome contem MERCADO" pega o debito no MERCADO EXEMPLO
	 * e o Pix ao MERCADO EXEMPLO CENTRO, que sao favorecidos diferentes. Editar a regra a
	 * partir de uma delas acrescenta valor e extraordinario; desfazer volta cada passo. Juntar
	 * favorecidos leva as regras do que some.
	 */
	@Test
	void globalRuleCrossesPayeesMarksExtraordinaryAndUndoes() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		String july = SantanderFixture.AUGUST_2026.replace("05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
				"05/08 PIX ENVIADO Outra Pessoa - 65,00-\nPIX ENVIADO MERCADO EXEMPLO CENTRO - 35,00-\n")
			.replace("agosto/2026", "julho/2026")
			.replace("/08", "/07")
			.replace("31/07", "30/06");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(july));

		long debit = id(find(client, "2026-07", "-50.0"));
		long pix = id(find(client, "2026-07", "-35.0"));
		String contains = "?byPayee=false&counterpartyOp=CONTAINS&counterpartyText=mercado";
		assertThat(scope(client, debit, contains)).isEqualTo(2);

		Map<String, Object> body = new HashMap<>();
		body.put("byPayee", false);
		body.put("counterpartyOp", "CONTAINS");
		body.put("counterpartyText", "mercado");
		body.put("categoryId", COMPRAS);
		Map<String, Object> created = client.post()
			.uri("/api/transactions/" + debit + "/rule")
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(created.get("changed")).isEqualTo(2);
		for (String amount : List.of("-50.0", "-35.0")) {
			Map<String, Object> t = find(client, "2026-07", amount);
			assertThat(t.get("categoryId")).isEqualTo((int) COMPRAS);
			assertThat(t.get("categorySource")).isEqualTo("RULE");
			Map<?, ?> rule = (Map<?, ?>) t.get("matchedRule");
			assertThat(rule.get("counterpartyOp")).isEqualTo("CONTAINS");
			assertThat(rule.get("counterpartyText")).isEqualTo("MERCADO");
		}

		// a partir do Pix, a mesma regra ganha "a partir de R$ 35" e marca extraordinario
		body.put("amountMin", 35);
		body.put("extraordinary", true);
		Map<String, Object> edited = client.post()
			.uri("/api/transactions/" + pix + "/rule")
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(find(client, "2026-07", "-50.0").get("extraordinary")).isEqualTo(true);
		assertThat(find(client, "2026-07", "-35.0").get("extraordinary")).isEqualTo(true);
		assertThat(((Map<?, ?>) find(client, "2026-07", "-35.0").get("matchedRule")).get("id"))
			.isEqualTo(((Map<?, ?>) find(client, "2026-07", "-50.0").get("matchedRule")).get("id"));

		// desfazer a edicao: a regra volta a ser so o "contem", sem extraordinario
		client.post().uri("/api/history/" + edited.get("batchId") + "/undo").retrieve().toBodilessEntity();
		assertThat(find(client, "2026-07", "-50.0").get("extraordinary")).isEqualTo(false);
		assertThat(((Map<?, ?>) find(client, "2026-07", "-50.0").get("matchedRule")).get("amountMin")).isNull();
		// desfazer a criacao: a regra sai e as duas voltam para a revisao
		client.post().uri("/api/history/" + created.get("batchId") + "/undo").retrieve().toBodilessEntity();
		assertThat(find(client, "2026-07", "-50.0").get("categoryId")).isNull();
		assertThat(find(client, "2026-07", "-35.0").get("matchedRule")).isNull();

		// regra do favorecido Outra Pessoa; juntar a pessoa em outro favorecido leva a regra
		long sixtyFive = id(find(client, "2026-07", "-65.0"));
		Map<String, Object> futebol = new HashMap<>(Map.of("amountMin", 65, "amountMax", 65, "title", "Futebol"));
		client.post().uri("/api/transactions/" + sixtyFive + "/rule").body(futebol).retrieve().toBodilessEntity();
		long centro = ((Number) client.post()
			.uri("/api/payees")
			.body(Map.of("key", "MERCADO EXEMPLO CENTRO"))
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			})
			.get("id")).longValue();
		client.post()
			.uri("/api/payees/" + centro + "/merge")
			.body(Map.of("key", "OUTRA PESSOA"))
			.retrieve()
			.toBodilessEntity();
		Map<String, Object> afterMerge = find(client, "2026-07", "-65.0");
		assertThat(afterMerge.get("name")).isEqualTo("Futebol");
		assertThat(((Number) ((Map<?, ?>) afterMerge.get("matchedRule")).get("payeeId")).longValue()).isEqualTo(centro);
	}

	private static int scope(RestClient client, long id, String query) {
		Map<String, Integer> result = client.get()
			.uri("/api/transactions/" + id + "/rule-scope" + query)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return result.get("count");
	}

	private static int changed(RestClient.RequestBodySpec request) {
		Map<String, Integer> result = request.retrieve().body(new ParameterizedTypeReference<>() {
		});
		return result.get("changed");
	}

	/** A transacao do mes com este valor. */
	private static Map<String, Object> find(RestClient client, String period, String amount) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/transactions?period=" + period)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(t -> Double.parseDouble(amount) == ((Number) t.get("amount")).doubleValue())
			.findFirst()
			.orElseThrow();
	}

	/** A linha da tela Favorecidos da Pessoa Exemplo. */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> entry(RestClient client) {
		List<Map<String, Object>> all = client.get()
			.uri("/api/payees")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		return all.stream()
			.filter(e -> ((List<Map<String, Object>>) e.get("aliases")).stream()
				.anyMatch(a -> "PESSOA EXEMPLO".equals(a.get("key"))))
			.findFirst()
			.orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Map<String, Object> map, String key) {
		return (List<Map<String, Object>>) map.get(key);
	}

	private static long id(Map<String, Object> transaction) {
		return ((Number) transaction.get("id")).longValue();
	}
}
