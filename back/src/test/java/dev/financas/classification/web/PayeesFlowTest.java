package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A tela Favorecidos (ADR-0008): o nome cortado é sugerido para juntar; juntar leva as regras do outro;
 * desfazer recria o outro com os mesmos identificadores e regras.
 */
class PayeesFlowTest extends ClassificationFlowTest {

	@Test
	void mergingACutNameAndUndoingIt() {
		long checking = checking("Santander");
		long people = category("Pessoas");
		JsonNode full = pix(checking, "-10.00", "2026-08-02", "Rosana Aparecida Dias Lima");
		JsonNode cut = pix(checking, "-20.00", "2026-08-03", "ROSANA APARECIDA DIAS LIM");
		long rosana = api().post(Map.of("transactionId", full.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long other = api().post(Map.of("transactionId", cut.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long rule = createRule(Map.of("payeeId", other, "direction", "OUT", "amountMin", "20", "amountMax", "20",
				"title", "Presente")).ok().get("rule").get("id").asLong();

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == rosana).findFirst().orElseThrow();
		assertThat(list(entry.get("mergeSuggestions"))).singleElement()
			.satisfies(s -> assertThat(s.get("payeeId").asLong()).isEqualTo(other));

		JsonNode merged = api().post(Map.of("otherId", other), "/api/payees/{id}/merge", rosana).ok();
		assertThat(list(merged.get("payee").get("identifiers"))).hasSize(2);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(rosana);
		Map<String, Object> changes = new HashMap<>(Map.of("nickname", "Rosana", "defaultAccountId", people));
		api().put(changes, "/api/payees/{id}", rosana).ok();
		assertThat(counterAccount(transaction(full.get("id").asLong()))).isEqualTo(people);

		undo(api().get("/api/history?limit=1").ok().get("batches").get(0).get("id").asLong()).ok();
		undo(merged.get("batchId").asLong()).ok();

		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(rosana, other);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(other);
		assertThat(pending(transaction(full.get("id").asLong()))).isTrue();
	}

	@Test
	void standardizingNamesFillsOnlyTheEmptyNicknamesInOneBatchThatUndoes() {
		long checking = checking("Nubank");
		JsonNode padaria = pix(checking, "-10.00", "2026-09-02", "PADARIA DO ZÉ LTDA");
		JsonNode mercado = pix(checking, "-20.00", "2026-09-03", "MERCADO BOM PRECO");
		JsonNode ifood = pix(checking, "-30.00", "2026-09-04", "iFood");
		long padariaId = createPayee(padaria);
		long mercadoId = createPayee(mercado);
		long ifoodId = createPayee(ifood);
		// o favorecido nasce com o apelido já escrito; o que ficou vazio (ou foi dado por você) tem de sobreviver
		clearNickname(padariaId);
		api().put(new HashMap<>(Map.of("nickname", "MERCADÃO DO BAIRRO")), "/api/payees/{id}", mercadoId).ok();
		assertThat(nickname(ifoodId)).isNull();

		JsonNode preview = api().get("/api/payees/standardize").ok();
		assertThat(list(preview)).singleElement().satisfies(p -> {
			assertThat(p.get("payeeId").asLong()).isEqualTo(padariaId);
			assertThat(p.get("from").asString()).isEqualTo("PADARIA DO ZÉ LTDA");
			assertThat(p.get("to").asString()).isEqualTo("Padaria do Zé Ltda");
		});
		assertThat(nickname(padariaId)).isNull();

		JsonNode applied = api().post(Map.of(), "/api/payees/standardize").ok();
		assertThat(applied.get("count").asInt()).isEqualTo(1);
		assertThat(nickname(padariaId)).isEqualTo("Padaria do Zé Ltda");
		assertThat(nickname(mercadoId)).isEqualTo("MERCADÃO DO BAIRRO");
		assertThat(nickname(ifoodId)).isNull();
		assertThat(resolution(padaria.get("id").asLong()).get("name").asString()).isEqualTo("Padaria do Zé Ltda");
		assertThat(list(api().get("/api/payees/standardize").ok())).isEmpty();
		assertThat(api().post(Map.of(), "/api/payees/standardize").ok().get("batchId").isNull()).isTrue();

		undo(applied.get("batchId").asLong()).ok();
		assertThat(nickname(padariaId)).isNull();
		assertThat(nickname(mercadoId)).isEqualTo("MERCADÃO DO BAIRRO");
	}

	@Test
	void anUppercaseNameLongerThanTheNicknameLimitIsLeftOutInsteadOfFailingTheBatch() {
		long checking = checking("Bradesco");
		JsonNode longName = pix(checking, "-10.00", "2026-09-02",
				"SHPP BRASIL INSTITUICAO DE PAGAMENTO E SERVICOS DE PAGAMENTOS LTDA");
		JsonNode shortName = pix(checking, "-20.00", "2026-09-03", "PADARIA DO ZÉ LTDA");
		long longId = createPayee(longName);
		long shortId = createPayee(shortName);
		clearNickname(longId);
		clearNickname(shortId);

		assertThat(list(api().get("/api/payees/standardize").ok())).singleElement()
			.satisfies(p -> assertThat(p.get("payeeId").asLong()).isEqualTo(shortId));
		assertThat(api().post(Map.of(), "/api/payees/standardize").ok().get("count").asInt()).isEqualTo(1);
		assertThat(nickname(shortId)).isEqualTo("Padaria do Zé Ltda");
		assertThat(nickname(longId)).isNull();
	}

	@Test
	void aNewPayeeFromAnUppercaseNameStartsWithTheStandardizedNickname() {
		long checking = checking("C6");
		JsonNode tx = pix(checking, "-10.00", "2026-09-02", "LOJA DO JOAO");

		long id = createPayee(tx);

		assertThat(nickname(id)).isEqualTo("Loja do Joao");
		assertThat(resolution(tx.get("id").asLong()).get("name").asString()).isEqualTo("Loja do Joao");
	}

	@Test
	void anUppercaseNameWithoutPayeeIsShownStandardizedAndStillFoundInUppercase() {
		long checking = checking("Inter");
		JsonNode tx = pix(checking, "-10.00", "2026-09-02", "EMPORIO SEM CADASTRO");

		assertThat(resolution(tx.get("id").asLong()).get("name").asString()).isEqualTo("Emporio Sem Cadastro");
		assertThat(payees().stream().map(p -> p.get("name").asString())).contains("Emporio Sem Cadastro");
	}

	private long createPayee(JsonNode transaction) {
		return api().post(Map.of("transactionId", transaction.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
	}

	private void clearNickname(long payeeId) {
		api().put(new HashMap<>(), "/api/payees/{id}", payeeId).ok();
	}

	private String nickname(long payeeId) {
		JsonNode nickname = payees().stream()
			.filter(p -> !p.get("id").isNull() && p.get("id").asLong() == payeeId)
			.findFirst()
			.orElseThrow()
			.get("nickname");
		return nickname.isNull() ? null : nickname.asString();
	}

	@Test
	void separatingANameLeavesTheClassifiedWhereTheyAreAndTheNextOnesGoToReview() {
		long checking = checking("Itaú");
		long market = category("Mercadinho");
		JsonNode a = pix(checking, "-10.00", "2026-09-02", "Aurora");
		JsonNode b = pix(checking, "-20.00", "2026-09-03", "AuroraVilanova");
		long aurora = api().post(Map.of("transactionId", a.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().post(Map.of("name", "AuroraVilanova"), "/api/payees/{id}/merge", aurora).ok();
		api().put(new HashMap<>(Map.of("defaultAccountId", market)), "/api/payees/{id}", aurora).ok();
		assertThat(counterAccount(transaction(b.get("id").asLong()))).isEqualTo(market);

		api().post(Map.of("kind", "NAME", "value", "AURORAVILANOVA"), "/api/payees/{id}/separate", aurora).ok();

		// o que já foi classificado fica (ADR-0036: sem exceção da identidade); a próxima do nome separado é pendente
		assertThat(counterAccount(transaction(b.get("id").asLong()))).isEqualTo(market);
		assertThat(counterAccount(transaction(a.get("id").asLong()))).isEqualTo(market);
		assertThat(pending(pix(checking, "-30.00", "2026-09-04", "AuroraVilanova"))).isTrue();
	}

	@Test
	void theAccountOfItsOwnTransactionsIsNotADefault() {
		long checking = checking("Banco Azul");
		long savings = savings("Poupança Azul");
		JsonNode sent = pix(checking, "-50.00", "2026-09-04", "Teodoro");
		long teodoro = api().post(Map.of("transactionId", sent.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == teodoro).findFirst().orElseThrow();
		assertThat(list(entry.get("factAccountIds")).stream().map(JsonNode::asLong)).containsExactly(checking);

		var asDefault = api().put(new HashMap<>(Map.of("nickname", "Teodoro", "defaultAccountId", checking)),
				"/api/payees/{id}", teodoro);
		assertThat(asDefault.status()).isEqualTo(400);
		assertThat(asDefault.body().get("message").asString()).isEqualTo(
				"\"Banco Azul\" é a conta das transações de Teodoro: como categoria padrão, seria uma transferência para ela mesma");
		assertThat(pending(transaction(sent.get("id").asLong()))).isTrue();

		api().put(new HashMap<>(Map.of("defaultAccountId", savings)), "/api/payees/{id}", teodoro).ok();
		assertThat(counterAccount(transaction(sent.get("id").asLong()))).isEqualTo(savings);
	}

	@Test
	void joiningBringsTransactionsFromTheDefaultAccountAndIsRefused() {
		long checking = checking("Banco Verde");
		long savings = savings("Poupança Verde");
		JsonNode fromChecking = pix(checking, "-30.00", "2026-09-05", "Valquíria Souza");
		JsonNode fromSavings = pix(savings, "-40.00", "2026-09-06", "VALQUIRIA SOUZA SANTOS");
		pix(savings, "-45.00", "2026-09-07", "VALQUIRIA S");
		long valquiria = api().post(Map.of("transactionId", fromChecking.get("id").asLong()), "/api/payees").ok()
			.get("payee").get("id").asLong();
		api().put(new HashMap<>(Map.of("nickname", "Valquíria", "defaultAccountId", savings)), "/api/payees/{id}",
				valquiria).ok();
		long other = api().post(Map.of("transactionId", fromSavings.get("id").asLong()), "/api/payees").ok()
			.get("payee").get("id").asLong();

		var merged = api().post(Map.of("otherId", other), "/api/payees/{id}/merge", valquiria);
		var named = api().post(Map.of("name", "VALQUIRIA S"), "/api/payees/{id}/merge", valquiria);

		String refusal = "\"Poupança Verde\" é a conta das transações de Valquíria: como categoria padrão, seria uma transferência para ela mesma";
		assertThat(merged.status()).isEqualTo(400);
		assertThat(merged.body().get("message").asString()).isEqualTo(refusal);
		assertThat(named.status()).isEqualTo(400);
		assertThat(named.body().get("message").asString()).isEqualTo(refusal);
		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(valquiria, other);
		assertThat(counterAccount(transaction(fromChecking.get("id").asLong()))).isEqualTo(savings);
	}

	@Test
	void correctingByThePayeeWithTheAccountOfItsOtherTransactionsIsRefused() {
		long checking = checking("Banco Roxo");
		long savings = savings("Poupança Roxa");
		JsonNode fromChecking = pix(checking, "-60.00", "2026-09-08", "Wanderley");
		pix(savings, "-70.00", "2026-09-09", "Wanderley");

		var refused = correct(fromChecking.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", savings, "title", "Wander"));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo(
				"\"Poupança Roxa\" é a conta das transações de Wander: como categoria padrão, seria uma transferência para ela mesma");
		assertThat(pending(transaction(fromChecking.get("id").asLong()))).isTrue();
		assertThat(payees().stream().filter(p -> p.get("name").asString().equals("Wanderley")).map(p -> p.get("id")))
			.allMatch(JsonNode::isNull);
	}

	@Test
	void theAccountOfAPayeeIsARuleThatFollowsTheEditsAndTheUndo() {
		long checking = checking("Banco Rosa");
		long market = category("Feira Livre");
		long bakery = category("Padaria Rosa");
		long savings = savings("Reserva Rosa");
		long payee = createPayee(pix(checking, "-10.00", "2026-09-02", "Hortifruti Rosa"));

		api().put(new HashMap<>(Map.of("defaultAccountId", market)), "/api/payees/{id}", payee).ok();
		assertThat(payeeRules(payee)).singleElement().satisfies(rule -> {
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(market);
			assertThat(rule.get("direction").isNull()).isTrue();
		});
		long ruleId = payeeRules(payee).getFirst().get("id").asLong();

		api().put(new HashMap<>(Map.of("defaultAccountId", bakery)), "/api/payees/{id}", payee).ok();
		assertThat(payeeRules(payee)).singleElement().satisfies(rule -> {
			assertThat(rule.get("id").asLong()).isEqualTo(ruleId);
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(bakery);
		});

		// uma conta sua é uma regra como outra qualquer: a transferência vem da classe da conta
		long batch = api().put(new HashMap<>(Map.of("defaultAccountId", savings)), "/api/payees/{id}", payee).ok()
			.get("batchId").asLong();
		assertThat(payeeRules(payee)).singleElement().satisfies(rule -> {
			assertThat(rule.get("id").asLong()).isEqualTo(ruleId);
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(savings);
		});

		undo(batch).ok();
		assertThat(payeeRules(payee)).singleElement().satisfies(rule -> {
			assertThat(rule.get("id").asLong()).isEqualTo(ruleId);
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(bakery);
		});

		api().put(new HashMap<>(), "/api/payees/{id}", payee).ok();
		assertThat(payeeRules(payee)).isEmpty();
	}

	@Test
	void thePayeeWithTheTwoDirectionRulesShowsTheCommonAccountAndTheUpdateReplacesThemWithOneWithoutDirection() {
		long checking = checking("Banco Lilás");
		long savings = savings("Reserva Lilás");
		long market = category("Feira Lilás");
		long payee = createPayee(pix(checking, "-10.00", "2026-09-02", "Hortifruti Lilás"));
		createRule(Map.of("payeeId", payee, "direction", "OUT", "counterAccountId", savings)).ok();
		createRule(Map.of("payeeId", payee, "direction", "IN", "counterAccountId", savings)).ok();

		JsonNode listed = payees().stream().filter(p -> p.get("id").asLong() == payee).findFirst().orElseThrow();
		assertThat(listed.get("defaultAccountId").asLong()).isEqualTo(savings);
		// a mesma conta de novo não muda nada
		api().put(new HashMap<>(Map.of("defaultAccountId", savings)), "/api/payees/{id}", payee).ok();
		assertThat(payeeRules(payee)).hasSize(2);

		JsonNode changed = api().put(new HashMap<>(Map.of("defaultAccountId", market)), "/api/payees/{id}", payee).ok();

		assertThat(changed.get("payee").get("defaultAccountId").asLong()).isEqualTo(market);
		assertThat(payeeRules(payee)).singleElement().satisfies(rule -> {
			assertThat(rule.get("direction").isNull()).isTrue();
			assertThat(rule.get("counterAccountId").asLong()).isEqualTo(market);
		});
	}

	@Test
	void joiningDropsTheDirectionRuleOfTheAbsorbedPayeeThatTheOneKeptCoversAndMovesTheOthers() {
		long checking = checking("Banco Cinza");
		long market = category("Mercado Cinza");
		long bakery = category("Padaria Cinza");
		long gifts = category("Presentes Cinza");
		long kept = createPayee(pix(checking, "-10.00", "2026-09-02", "Casa Cinza"));
		long absorbed = createPayee(pix(checking, "-20.00", "2026-09-03", "Casa Cinza Loja"));
		createRule(Map.of("payeeId", kept, "direction", "IN", "counterAccountId", market)).ok();
		api().put(new HashMap<>(Map.of("defaultAccountId", bakery)), "/api/payees/{id}", absorbed).ok();
		createRule(Map.of("payeeId", absorbed, "direction", "IN", "counterAccountId", gifts)).ok();

		api().post(Map.of("otherId", absorbed), "/api/payees/{id}/merge", kept).ok();

		// a de entrada do absorvido sai (a do que fica já cobre a entrada); a sem direção, que ele não cobre, passa
		assertThat(payeeRules(kept)).extracting(rule -> rule.get("counterAccountId").asLong())
			.containsExactlyInAnyOrder(market, bakery);
		assertThat(payeeRules(absorbed)).isEmpty();
	}

	private List<JsonNode> payeeRules(long payee) {
		return rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> !rule.get("payeeId").isNull() && rule.get("payeeId").asLong() == payee)
			.toList();
	}
}
