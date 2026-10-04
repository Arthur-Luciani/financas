package dev.financas.presentation.web.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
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

		// previa antes de salvar: mudam o 60 de agosto e o de setembro
		Map<String, Object> asked = new HashMap<>(
				Map.of("amountMin", 60, "amountMax", 60, "title", "Futebol", "categoryId", HOBBIES));
		assertThat(list(preview(client, aug60, asked), "changes")).hasSize(2);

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

		// a tela Regras lista o futebol com quantas o seguem; desligar tira nome e categoria
		List<Map<String, Object>> all = client.get()
			.uri("/api/rules")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		Map<?, ?> listed = all.stream()
			.map(e -> (Map<?, ?>) e.get("rule"))
			.filter(r -> "Futebol".equals(r.get("title")))
			.findFirst()
			.orElseThrow();
		assertThat(listed.get("matchCount")).isEqualTo(2);
		Map<String, Object> off = new HashMap<>(Map.of("payeeId", listed.get("payeeId"), "direction", "OUT",
				"amountMin", 55, "amountMax", 65, "title", "Futebol", "categoryId", HOBBIES, "enabled", false));
		assertThat(changed(client.put().uri("/api/rules/" + listed.get("id")).body(off))).isEqualTo(2);
		assertThat(find(client, "2026-08", "-60.0").get("categoryId")).isNull();
		off.put("enabled", true);
		assertThat(changed(client.put().uri("/api/rules/" + listed.get("id")).body(off))).isEqualTo(2);

		// excluir as regras: o futebol perde nome e categoria (volta para a revisao)
		assertThat(changed(client.delete().uri("/api/rules/" + listed.get("id")))).isEqualTo(2);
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
		salaryRule.put("payeeId", fulano);
		client.post().uri("/api/rules").body(salaryRule).retrieve().toBodilessEntity();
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
		Map<String, Object> body = new HashMap<>();
		body.put("byPayee", false);
		body.put("counterpartyOp", "CONTAINS");
		body.put("counterpartyText", "mercado");
		body.put("categoryId", COMPRAS);
		assertThat(list(preview(client, debit, body), "changes")).hasSize(2);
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

	/**
	 * Previa (ADR-0012, item 5), em junho: uma manual que a regra casa e passa a segui-la; uma
	 * regra nova no topo que tira transacoes de outra; e a de baixo, editada, escondida pela
	 * de cima.
	 */
	@Test
	void previewListsChangesManualsTakenAndShadowed() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		String june = SantanderFixture.AUGUST_2026
			.replace("05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
					"05/08 PIX ENVIADO Pessoa Junho - 65,00-\nPIX ENVIADO PADARIA JUNHO CENTRO - 35,00-\n")
			.replace("MERCADO EXEMPLO", "PADARIA JUNHO")
			.replace("agosto/2026", "junho/2026")
			.replace("/08", "/06")
			.replace("31/07", "31/05");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(june));
		long debit = id(find(client, "2026-06", "-50.0"));
		long centro = id(find(client, "2026-06", "-35.0"));
		long pessoa = id(find(client, "2026-06", "-65.0"));

		// a padaria do centro e escolhida a mao (Compras)
		client.post()
			.uri("/api/transactions/" + centro + "/correction")
			.body(Map.of("categoryId", COMPRAS))
			.retrieve()
			.toBodilessEntity();

		// "nome contem PADARIA JUNHO" -> Hobbies: muda o debito; a manual so aparece na lista
		Map<String, Object> padaria = new HashMap<>(Map.of("byPayee", false, "counterpartyOp", "CONTAINS",
				"counterpartyText", "padaria junho", "categoryId", HOBBIES));
		Map<String, Object> first = preview(client, debit, padaria);
		assertThat(list(first, "changes")).extracting(c -> ((Number) c.get("transactionId")).longValue())
			.containsExactly(debit);
		assertThat(list(first, "manual")).extracting(c -> ((Number) c.get("transactionId")).longValue())
			.containsExactly(centro);

		// salvar adotando a manual: as duas seguem a regra
		padaria.put("adopt", List.of(centro));
		assertThat(changed(client.post().uri("/api/transactions/" + debit + "/rule").body(padaria))).isEqualTo(2);
		assertThat(find(client, "2026-06", "-35.0").get("categorySource")).isEqualTo("RULE");
		assertThat(find(client, "2026-06", "-35.0").get("categoryId")).isEqualTo((int) HOBBIES);
		Map<?, ?> padariaRule = (Map<?, ?>) find(client, "2026-06", "-50.0").get("matchedRule");

		// a partir da Pessoa Junho, "nome contem JUNHO, PIX ENVIADO, a partir de R$ 30" ->
		// Compras, no topo: tira o Pix do centro da regra da padaria
		Map<String, Object> wide = new HashMap<>(Map.of("byPayee", false, "counterpartyOp", "CONTAINS",
				"counterpartyText", "junho", "amountMin", 30, "descriptionOp", "IS", "descriptionText", "PIX ENVIADO",
				"categoryId", COMPRAS));
		Map<String, Object> second = preview(client, pessoa, wide);
		List<Map<String, Object>> taken = list(second, "takenFrom");
		assertThat(taken).hasSize(1);
		assertThat(taken.get(0).get("ruleId")).isEqualTo(padariaRule.get("id"));
		assertThat(taken.get(0).get("count")).isEqualTo(1);
		client.post().uri("/api/transactions/" + pessoa + "/rule").body(wide).retrieve().toBodilessEntity();
		Map<?, ?> wideRule = (Map<?, ?>) find(client, "2026-06", "-65.0").get("matchedRule");

		// editar a da padaria pela tela de regras: a de cima continua com o Pix do centro
		Map<String, Object> edited = new HashMap<>(Map.of("id", padariaRule.get("id"), "counterpartyOp", "CONTAINS",
				"counterpartyText", "PADARIA JUNHO", "title", "Padaria", "categoryId", HOBBIES));
		Map<String, Object> third = client.post()
			.uri("/api/rules/preview")
			.body(Map.of("rule", edited))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		List<Map<String, Object>> shadowed = list(third, "shadowedBy");
		assertThat(shadowed).extracting(r -> r.get("ruleId")).containsExactly(wideRule.get("id"));
		assertThat(shadowed.get(0).get("count")).isEqualTo(1);
		// o nome "Padaria" muda as duas (nome e categoria sao resolvidos separados)
		assertThat(list(third, "changes")).hasSize(2);

		// excluir a de cima: o Pix do centro volta para a da padaria; a Pessoa fica sem regra
		Map<String, Object> deleting = client.post()
			.uri("/api/rules/preview")
			.body(Map.of("rule", Map.of("id", wideRule.get("id"), "amountMin", 30, "categoryId", COMPRAS),
					"delete", true))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(list(deleting, "changes")).extracting(c -> c.get("pendingAfter")).containsExactlyInAnyOrder(false,
				true);

		// reordenar: a da padaria passa a vir antes da de cima, e o Pix do centro volta para ela
		List<Map<String, Object>> rules = client.get()
			.uri("/api/rules")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		List<Object> ids = new ArrayList<>(rules.stream().map(e -> ((Map<?, ?>) e.get("rule")).get("id")).toList());
		ids.remove(padariaRule.get("id"));
		ids.add(ids.indexOf(wideRule.get("id")), padariaRule.get("id"));
		assertThat(changed(client.put().uri("/api/rules/order").body(ids))).isEqualTo(1);
		assertThat(find(client, "2026-06", "-35.0").get("categoryId")).isEqualTo((int) HOBBIES);
	}

	/**
	 * Sugestoes (ADR-0012, item 7), em maio: duas compras na PADARIA MAIO escolhidas a mao em
	 * Hobbies sugerem a categoria padrao; dispensada, some. Com o padrao feito, o debito na
	 * PADARIA MAIO CENTRO (pendente) sugere "nome comeca com PADARIA MAIO", adotando as duas.
	 */
	@Test
	void suggestionsFromRepeatedChoicesAndSimilarNames() throws IOException {
		RestClient client = ApiTestSupport.client(port);
		String may = SantanderFixture.AUGUST_2026
			.replace("05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
					"05/08 PIX ENVIADO PADARIA MAIO - 60,00-\nPIX ENVIADO PADARIA MAIO - 40,00-\n")
			.replace("MERCADO EXEMPLO", "PADARIA MAIO CENTRO")
			.replace("agosto/2026", "maio/2026")
			.replace("/08", "/05")
			.replace("31/07", "30/04");
		ApiTestSupport.upload(client, ApiTestSupport.pdfWithText(may));
		long sixty = id(find(client, "2026-05", "-60.0"));
		long forty = id(find(client, "2026-05", "-40.0"));
		long debit = id(find(client, "2026-05", "-50.0"));

		for (long id : List.of(sixty, forty)) {
			client.post()
				.uri("/api/transactions/" + id + "/correction")
				.body(Map.of("categoryId", HOBBIES))
				.retrieve()
				.toBodilessEntity();
		}
		List<Map<String, Object>> repeated = suggestions(client, forty);
		assertThat(repeated).hasSize(1);
		assertThat(repeated.get(0).get("kind")).isEqualTo("REPEATED");
		Map<?, ?> proposal = (Map<?, ?>) repeated.get(0).get("proposal");
		assertThat(proposal.get("byPayee")).isEqualTo(true);
		assertThat(proposal.get("categoryId")).isEqualTo((int) HOBBIES);

		// "nao sugerir de novo"
		client.post()
			.uri("/api/rules/suggestions/dismiss")
			.body(Map.of("signature", repeated.get(0).get("signature")))
			.retrieve()
			.toBodilessEntity();
		assertThat(suggestions(client, forty)).isEmpty();

		// com o padrao da PADARIA MAIO feito, o debito da filial sugere "comeca com"
		long padaria = ((Number) client.post()
			.uri("/api/payees")
			.body(Map.of("key", "PADARIA MAIO"))
			.retrieve()
			.body(new ParameterizedTypeReference<Map<String, Object>>() {
			})
			.get("id")).longValue();
		client.put()
			.uri("/api/payees/" + padaria)
			.body(Map.of("nickname", "Padaria", "defaultCategoryId", HOBBIES, "self", false))
			.retrieve()
			.toBodilessEntity();
		List<Map<String, Object>> similar = suggestions(client, debit);
		assertThat(similar).hasSize(1);
		assertThat(similar.get(0).get("kind")).isEqualTo("SIMILAR");
		Map<?, ?> rule = (Map<?, ?>) similar.get(0).get("proposal");
		assertThat(rule.get("counterpartyOp")).isEqualTo("STARTS_WITH");
		assertThat(rule.get("counterpartyText")).isEqualTo("PADARIA MAIO");
		assertThat(rule.get("title")).isEqualTo("Padaria");
		assertThat(similar.get(0).get("reach")).isEqualTo(1);
		assertThat((List<?>) similar.get(0).get("adopt")).hasSize(2);

		// aceitar = criar a regra como a sidebar faz, adotando as manuais
		Map<String, Object> body = new HashMap<>(Map.of("byPayee", false, "counterpartyOp", "STARTS_WITH",
				"counterpartyText", "PADARIA MAIO", "title", "Padaria", "categoryId", HOBBIES, "adopt",
				similar.get(0).get("adopt")));
		assertThat(changed(client.post().uri("/api/transactions/" + debit + "/rule").body(body))).isEqualTo(3);
		assertThat(find(client, "2026-05", "-50.0").get("name")).isEqualTo("Padaria");
		assertThat(find(client, "2026-05", "-60.0").get("categorySource")).isEqualTo("RULE");
		// seguindo a regra, nao ha mais o que sugerir
		assertThat(suggestions(client, debit)).isEmpty();
	}

	private static List<Map<String, Object>> suggestions(RestClient client, long id) {
		return client.get()
			.uri("/api/rules/suggestions?transactionId=" + id)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
	}

	private static Map<String, Object> preview(RestClient client, long id, Map<String, Object> body) {
		return client.post()
			.uri("/api/transactions/" + id + "/rule/preview")
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
	}

	private static int changed(RestClient.RequestHeadersSpec<?> request) {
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
