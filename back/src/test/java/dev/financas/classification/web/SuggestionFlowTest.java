package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * As sugestões (ADR-0012, item 7; ADR-0014, item 6): a correção repetida vira a conta padrão quando
 * aceita; "não sugerir" some; a transferência entre contas suas é sugerida para juntar.
 */
class SuggestionFlowTest extends ClassificationFlowTest {

	@Test
	void aRepeatedManualChoiceIsSuggestedAndAccepted() {
		long checking = checking("Santander");
		long market = category("Mercado");
		JsonNode one = pix(checking, "-40.00", "2026-08-02", "Primor Supermerca");
		JsonNode two = pix(checking, "-60.00", "2026-08-09", "Primor Supermerca");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "Primor Supermerca");
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();

		List<JsonNode> suggestions = list(
				api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.get("kind").asString()).isEqualTo("REPEATED");
			assertThat(s.get("text").asString())
				.isEqualTo("Você pôs 2 de Primor Supermerca em Mercado à mão. Sempre que for Primor Supermerca, Mercado?");
			assertThat(s.get("reach").asInt()).isEqualTo(1);
			assertThat(s.get("command").get("scope").asString()).isEqualTo("PAYEE");
		});

		JsonNode accepted = api().post(suggestions.getFirst().get("command"), "/api/transactions/{id}/correction",
				three.get("id").asLong()).ok();

		assertThat(counterAccount(accepted.get("transaction"))).isEqualTo(market);
		assertThat(accepted.get("transaction").get("source").asString()).isEqualTo("RULE");
		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok()))
			.isEmpty();
		JsonNode next = pix(checking, "-15.00", "2026-08-30", "Primor Supermerca");
		assertThat(counterAccount(next)).isEqualTo(market);
	}

	@Test
	void aRepeatedValueToAPersonIsSuggestedAsARuleInTheCorrectionFormat() {
		long checking = checking("Banrisul");
		long sport = category("Futebol");
		JsonNode one = pixToPerson(checking, "-55.00", "2026-08-02", "Gicarlos Silva");
		JsonNode two = pixToPerson(checking, "-55.00", "2026-08-09", "Gicarlos Silva");
		JsonNode three = pixToPerson(checking, "-55.00", "2026-08-16", "Gicarlos Silva");
		correct(one.get("id").asLong(), Map.of("accountId", sport)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", sport)).ok();

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst();
		JsonNode command = suggestion.get("command");

		assertThat(command.get("scope").asString()).isEqualTo("RULE");
		assertThat(command.get("payeeOfTransaction").asBoolean()).isTrue();
		assertThat(command.get("rule").get("direction").asString()).isEqualTo("OUT");
		assertThat(command.get("rule").get("amountMin").decimalValue()).isEqualByComparingTo("55");
		assertThat(command.has("byPayee")).isFalse();

		api().post(command, "/api/transactions/{id}/correction", three.get("id").asLong()).ok();

		JsonNode next = pixToPerson(checking, "-55.00", "2026-09-01", "Gicarlos Silva");
		assertThat(counterAccount(next)).isEqualTo(sport);
		assertThat(next.get("source").asString()).isEqualTo("RULE");
	}

	@Test
	void aDismissedSuggestionDoesNotComeBack() {
		long checking = checking("Itaú");
		long bars = category("Bares");
		JsonNode one = pix(checking, "-40.00", "2026-09-02", "Bar do Alemão");
		JsonNode two = pix(checking, "-60.00", "2026-09-09", "Bar do Alemão");
		JsonNode three = pix(checking, "-30.00", "2026-09-16", "Bar do Alemão");
		correct(one.get("id").asLong(), Map.of("accountId", bars)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", bars)).ok();
		String signature = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst()
			.get("signature")
			.asString();

		api().post(Map.of("signature", signature), "/api/rules/suggestions/dismiss");

		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok()))
			.isEmpty();
	}

	@Test
	void aTransferBetweenYourAccountsIsSuggestedForJoining() {
		long checking = checking("Nubank");
		long savings = savings("Caixinha");
		JsonNode out = pix(checking, "-300.00", "2026-10-01", "Eu Mesmo");
		JsonNode in = pix(savings, "300.00", "2026-10-02", "Eu Mesmo");
		JsonNode lone = pix(checking, "-77.00", "2026-10-01", "Outro");
		JsonNode loneIn = pix(savings, "77.00", "2026-10-03", "Outro");

		List<JsonNode> suggestions = list(api().get("/api/join-suggestions").ok());
		JsonNode transfer = suggestions.stream()
			.filter(s -> s.get("first").get("id").asLong() == out.get("id").asLong())
			.findFirst()
			.orElseThrow();
		assertThat(transfer.get("kind").asString()).isEqualTo("TRANSFER");
		assertThat(transfer.get("second").get("id").asLong()).isEqualTo(in.get("id").asLong());

		JsonNode joined = api().post(Map.of("otherId", in.get("id").asLong()), "/api/transactions/{id}/join",
				out.get("id").asLong()).ok().get("transaction");
		assertThat(natures(joined)).containsExactly("TRANSFER");

		String other = suggestions.stream()
			.filter(s -> s.get("first").get("id").asLong() == lone.get("id").asLong())
			.findFirst()
			.orElseThrow()
			.get("signature")
			.asString();
		api().post(Map.of("signature", other), "/api/join-suggestions/dismiss");
		assertThat(list(api().get("/api/join-suggestions").ok()))
			.noneMatch(s -> s.get("second").get("id").asLong() == loneIn.get("id").asLong());
	}

	@Test
	void theRepeatedSuggestionWritesTheNameTheWayTheScreenShowsIt() {
		long checking = checking("Display Bank 1");
		long market = category("Mercado Display");
		JsonNode one = pix(checking, "-40.00", "2026-08-02", "CAFETERIA GRAO DOURADO");
		JsonNode two = pix(checking, "-60.00", "2026-08-09", "CAFETERIA GRAO DOURADO");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "CAFETERIA GRAO DOURADO");
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).isEqualTo(
				"Você pôs 2 de Cafeteria Grao Dourado em Mercado Display à mão. Sempre que for Cafeteria Grao Dourado, Mercado Display?");
	}

	@Test
	void theRepeatedSuggestionUsesTheNicknameWhenThePayeeHasOne() {
		long checking = checking("Display Bank 2");
		long market = category("Mercado Apelido");
		JsonNode one = pix(checking, "-40.00", "2026-08-02", "EMPORIO DO ZE LTDA");
		JsonNode two = pix(checking, "-60.00", "2026-08-09", "EMPORIO DO ZE LTDA");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "EMPORIO DO ZE LTDA");
		long payee = api().post(Map.of("transactionId", one.get("id").asLong()), "/api/payees").ok().get("payee").get("id").asLong();
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();
		api().put(new java.util.HashMap<>(Map.of("nickname", "Zé do Empório")), "/api/payees/{id}", payee).ok();

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).contains("Zé do Empório").doesNotContain("EMPORIO");
	}

	@Test
	void theSimilarNameSuggestionWritesBothNamesTheWayTheScreenShowsThem() {
		long checking = checking("Display Bank 3");
		long food = category("Restaurante Display");
		JsonNode known = pix(checking, "-40.00", "2026-08-02", "AURORA VILA NOVA");
		correct(known.get("id").asLong(), Map.of("accountId", food, "scope", "PAYEE")).ok();
		JsonNode similar = pix(checking, "-30.00", "2026-08-16", "AURORA VILA VELHA");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", similar.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("kind").asString()).isEqualTo("SIMILAR");
		assertThat(suggestion.get("text").asString()).startsWith("Aurora Vila Velha parece Aurora Vila Nova. Tudo cujo nome começa com AURORA VILA ");
	}

	/** O dia do relógio do app (o do sistema, como o ClockConfig). */
	private static java.time.LocalDate today() {
		return java.time.LocalDate.now(java.time.ZoneId.systemDefault());
	}

	/** Três à mão em três categorias para o mesmo nome (a correção repetida não vale), todas nos últimos dias. */
	private long[] manualInThreeCategories(long checking, String name) {
		String recent = today().minusDays(5).toString();
		long a = category(name + " A");
		long b = category(name + " B");
		long c = category(name + " C");
		correct(pix(checking, "-10.00", recent, name).get("id").asLong(), Map.of("accountId", a)).ok();
		correct(pix(checking, "-100.00", recent, name).get("id").asLong(), Map.of("accountId", b)).ok();
		correct(pix(checking, "-200.00", recent, name).get("id").asLong(), Map.of("accountId", c)).ok();
		return new long[] { a, b, c };
	}

	@Test
	void aPayeeThatNeedsARuleIsSuggestedWithTheProposalAndAcceptingItCreatesTheRule() {
		long checking = checking("Needs Rule Bank");
		long[] accounts = manualInThreeCategories(checking, "Quitanda Pede Regra");
		JsonNode open = pix(checking, "-10.00", today().toString(), "Quitanda Pede Regra");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("kind").asString()).isEqualTo("NEEDS_RULE");
		assertThat(suggestion.get("text").asString()).isEqualTo(
				"Quitanda Pede Regra: 3 à mão em 3 categorias diferentes nos últimos 90 dias. Definir uma regra?");
		JsonNode command = suggestion.get("command");
		assertThat(command.get("scope").asString()).isEqualTo("RULE");
		assertThat(command.get("accountId").asLong()).isEqualTo(accounts[0]);
		assertThat(command.get("rule").get("amountMin").decimalValue()).isEqualByComparingTo("10");
		assertThat(command.get("rule").get("amountMax").decimalValue()).isEqualByComparingTo("10");

		JsonNode accepted = api().post(command, "/api/transactions/{id}/correction", open.get("id").asLong()).ok();

		assertThat(counterAccount(accepted.get("transaction"))).isEqualTo(accounts[0]);
	}

	@Test
	void theNeedsRuleSuggestionWritesTheNameTheWayTheScreenShowsIt() {
		long checking = checking("Needs Rule Bank 10");
		manualInThreeCategories(checking, "QUITANDA DO BAIRRO");
		JsonNode open = pix(checking, "-10.00", today().toString(), "QUITANDA DO BAIRRO");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).startsWith("Quitanda do Bairro: 3 à mão em 3 categorias");
	}

	@Test
	void aProposalWithoutAGroupComesWithTheValueAndNoAccount() {
		long checking = checking("Needs Rule Bank 2");
		manualInThreeCategories(checking, "Padaria Pede Regra");
		JsonNode open = pix(checking, "-50.00", today().toString(), "Padaria Pede Regra");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();
		JsonNode command = suggestion.get("command");

		assertThat(suggestion.get("reach").asInt()).isZero();
		assertThat(command.get("accountId").isNull()).isTrue();
		assertThat(command.get("rule").get("amountMin").decimalValue()).isEqualByComparingTo("50");
		assertThat(command.get("rule").get("amountMax").decimalValue()).isEqualByComparingTo("50");
	}

	@Test
	void aProposalWithoutAnAccountIsAcceptedOnceTheCategoryIsChosen() {
		long checking = checking("Needs Rule Bank 9");
		manualInThreeCategories(checking, "Armazem Pede Regra");
		long chosen = category("Armazem Escolhida");
		JsonNode open = pix(checking, "-50.00", today().toString(), "Armazem Pede Regra");
		java.util.Map<String, Object> command = new java.util.HashMap<>();
		JsonNode proposed = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst()
			.get("command");
		proposed.properties().forEach(e -> command.put(e.getKey(), e.getValue()));
		command.put("accountId", chosen);

		JsonNode accepted = api().post(command, "/api/transactions/{id}/correction", open.get("id").asLong()).ok();

		assertThat(counterAccount(accepted.get("transaction"))).isEqualTo(chosen);
		assertThat(pix(checking, "-50.00", today().toString(), "Armazem Pede Regra")).isNotNull();
	}

	@Test
	void dismissingNeedsRuleRemovesItFromTheReviewAndFromThePayeesList() {
		long checking = checking("Needs Rule Bank 3");
		manualInThreeCategories(checking, "Feira Pede Regra");
		JsonNode open = pix(checking, "-50.00", today().toString(), "Feira Pede Regra");
		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();
		assertThat(payeeHint("Feira Pede Regra")).isNotNull();

		api().post(Map.of("signature", suggestion.get("signature").asString()), "/api/rules/suggestions/dismiss").ok();

		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok()))
			.isEmpty();
		assertThat(payeeHint("Feira Pede Regra")).isNull();
	}

	@Test
	void thePayeesListCarriesTheReasonOnlyForThePayeeThatNeedsARule() {
		long checking = checking("Needs Rule Bank 4");
		manualInThreeCategories(checking, "Mercadinho Pede Regra");
		pix(checking, "-15.00", today().toString(), "Mercadinho Calmo");

		JsonNode hint = payeeHint("Mercadinho Pede Regra");

		assertThat(hint.get("signal").asString()).isEqualTo("MIXED_CATEGORIES");
		assertThat(hint.get("text").asString()).isEqualTo("3 à mão em 3 categorias diferentes nos últimos 90 dias");
		assertThat(hint.get("signature").asString()).startsWith("NEEDS_RULE:key:MERCADINHO PEDE REGRA");
		assertThat(payeeHint("Mercadinho Calmo")).isNull();
	}

	@Test
	void thePayeesListCarriesTheProposalMadeFromTheNewestOpenTransaction() {
		long checking = checking("Needs Rule Bank 5");
		long[] accounts = manualInThreeCategories(checking, "Doceria Pede Regra");
		pix(checking, "-100.00", today().toString(), "Doceria Pede Regra");

		JsonNode hint = payeeHint("Doceria Pede Regra");

		assertThat(hint.get("direction").asString()).isEqualTo("OUT");
		assertThat(hint.get("accountId").asLong()).as("o valor cai na faixa de um grupo só").isEqualTo(accounts[1]);
		assertThat(hint.get("amountMin").decimalValue()).isEqualByComparingTo("100");
		assertThat(hint.get("amountMax").decimalValue()).isEqualByComparingTo("100");
	}

	/** O motivo de a lista de favorecidos apontar este nome; nulo se não aponta. */
	private JsonNode payeeHint(String name) {
		JsonNode entry = list(api().get("/api/payees").ok()).stream()
			.filter(p -> p.get("name").asString().equals(name))
			.findFirst()
			.orElseThrow();
		return entry.get("ruleHint").isNull() ? null : entry.get("ruleHint");
	}
}
