package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * As sugestões (ADR-0012, item 7; ADR-0014, item 6; ADR-0040): a correção repetida, com 3 escolhas à mão
 * unânimes, vira a conta padrão quando aceita; o "pede regra" só vem com base; "não sugerir" some; a transferência
 * entre contas suas é sugerida para juntar.
 */
class SuggestionFlowTest extends ClassificationFlowTest {

	@Test
	void aRepeatedManualChoiceIsSuggestedAndAccepted() {
		long checking = checking("Santander");
		long market = category("Mercado");
		JsonNode one = pix(checking, "-40.00", "2026-08-02", "Primor Supermerca");
		JsonNode two = pix(checking, "-60.00", "2026-08-09", "Primor Supermerca");
		JsonNode before = pix(checking, "-70.00", "2026-08-12", "Primor Supermerca");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "Primor Supermerca");
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(before.get("id").asLong(), Map.of("accountId", market)).ok();

		List<JsonNode> suggestions = list(
				api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok());

		assertThat(suggestions).singleElement().satisfies(s -> {
			assertThat(s.get("kind").asString()).isEqualTo("REPEATED");
			assertThat(s.get("text").asString())
				.isEqualTo("Você pôs 3 deste favorecido em Mercado à mão. Sempre que for ele, Mercado?");
			assertThat(s.has("reach")).isFalse();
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
		JsonNode before = pixToPerson(checking, "-55.00", "2026-08-12", "Gicarlos Silva");
		JsonNode three = pixToPerson(checking, "-55.00", "2026-08-16", "Gicarlos Silva");
		correct(one.get("id").asLong(), Map.of("accountId", sport)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", sport)).ok();
		correct(before.get("id").asLong(), Map.of("accountId", sport)).ok();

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
		JsonNode before = pix(checking, "-70.00", "2026-09-12", "Bar do Alemão");
		JsonNode three = pix(checking, "-30.00", "2026-09-16", "Bar do Alemão");
		correct(one.get("id").asLong(), Map.of("accountId", bars)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", bars)).ok();
		correct(before.get("id").asLong(), Map.of("accountId", bars)).ok();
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
		// cada lado traz o nome mostrado da resolução, não o texto do banco (ADR-0046)
		assertThat(transfer.get("firstName").asString()).isEqualTo("Eu Mesmo");
		assertThat(transfer.get("secondName").asString()).isEqualTo("Eu Mesmo");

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
		JsonNode before = pix(checking, "-70.00", "2026-08-12", "CAFETERIA GRAO DOURADO");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "CAFETERIA GRAO DOURADO");
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(before.get("id").asLong(), Map.of("accountId", market)).ok();

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).isEqualTo(
				"Você pôs 3 deste favorecido em Mercado Display à mão. Sempre que for ele, Mercado Display?");
	}

	@Test
	void theRepeatedSuggestionSaysThisPayeeInsteadOfRepeatingTheName() {
		long checking = checking("Display Bank 2");
		long market = category("Mercado Apelido");
		JsonNode one = pix(checking, "-40.00", "2026-08-02", "EMPORIO DO ZE LTDA");
		JsonNode two = pix(checking, "-60.00", "2026-08-09", "EMPORIO DO ZE LTDA");
		JsonNode before = pix(checking, "-70.00", "2026-08-12", "EMPORIO DO ZE LTDA");
		JsonNode three = pix(checking, "-30.00", "2026-08-16", "EMPORIO DO ZE LTDA");
		long payee = api().post(Map.of("transactionId", one.get("id").asLong()), "/api/payees").ok().get("payee").get("id").asLong();
		correct(one.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(two.get("id").asLong(), Map.of("accountId", market)).ok();
		correct(before.get("id").asLong(), Map.of("accountId", market)).ok();
		api().put(new java.util.HashMap<>(Map.of("nickname", "Zé do Empório")), "/api/payees/{id}", payee).ok();

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", three.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).contains("deste favorecido").doesNotContain("EMPORIO").doesNotContain("Zé do Empório");
	}

	@Test
	void aSimilarNameIsNoLongerSuggested() {
		long checking = checking("Display Bank 3");
		long food = category("Restaurante Display");
		JsonNode known = pix(checking, "-40.00", "2026-08-02", "AURORA VILA NOVA");
		correct(known.get("id").asLong(), Map.of("accountId", food, "scope", "PAYEE")).ok();
		JsonNode similar = pix(checking, "-30.00", "2026-08-16", "AURORA VILA VELHA");

		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", similar.get("id").asLong()).ok()))
			.isEmpty();
	}

	/** O dia do relógio do app (o do sistema, como o ClockConfig). */
	private static java.time.LocalDate today() {
		return java.time.LocalDate.now(java.time.ZoneId.systemDefault());
	}

	/** Três à mão em três categorias para o mesmo nome (pede regra, mas nenhuma regra tem base), nos últimos dias. */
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

	/**
	 * Três à mão de 10 a 14 numa categoria e uma de 100 em outra, nos últimos dias: pede regra, e a faixa de 10 a 14
	 * tem base.
	 */
	private long[] manualWithABase(long checking, String name) {
		String recent = today().minusDays(5).toString();
		long a = category(name + " A");
		long b = category(name + " B");
		for (String value : List.of("-10.00", "-12.00", "-14.00")) {
			correct(pix(checking, value, recent, name).get("id").asLong(), Map.of("accountId", a)).ok();
		}
		correct(pix(checking, "-100.00", recent, name).get("id").asLong(), Map.of("accountId", b)).ok();
		return new long[] { a, b };
	}

	@Test
	void aPayeeThatNeedsARuleIsSuggestedWithTheProposalAndAcceptingItCreatesTheRule() {
		long checking = checking("Needs Rule Bank");
		long[] accounts = manualWithABase(checking, "Quitanda Pede Regra");
		JsonNode open = pix(checking, "-11.00", today().toString(), "Quitanda Pede Regra");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("kind").asString()).isEqualTo("NEEDS_RULE");
		assertThat(suggestion.get("text").asString()).isEqualTo(
				"Este favorecido: 4 à mão em 2 categorias diferentes nos últimos 90 dias. Definir uma regra?");
		JsonNode command = suggestion.get("command");
		assertThat(command.get("scope").asString()).isEqualTo("RULE");
		assertThat(command.get("accountId").asLong()).isEqualTo(accounts[0]);
		assertThat(command.get("rule").get("amountMin").decimalValue()).isEqualByComparingTo("10");
		assertThat(command.get("rule").get("amountMax").decimalValue()).isEqualByComparingTo("14");

		JsonNode accepted = api().post(command, "/api/transactions/{id}/correction", open.get("id").asLong()).ok();

		assertThat(counterAccount(accepted.get("transaction"))).isEqualTo(accounts[0]);
		JsonNode next = pix(checking, "-13.00", today().toString(), "Quitanda Pede Regra");
		assertThat(counterAccount(next)).isEqualTo(accounts[0]);
	}

	@Test
	void theNeedsRuleSuggestionSaysThisPayeeInsteadOfRepeatingTheName() {
		long checking = checking("Needs Rule Bank 10");
		manualWithABase(checking, "QUITANDA DO BAIRRO");
		JsonNode open = pix(checking, "-11.00", today().toString(), "QUITANDA DO BAIRRO");

		JsonNode suggestion = list(api().get("/api/rules/suggestions?transactionId={id}", open.get("id").asLong()).ok())
			.getFirst();

		assertThat(suggestion.get("text").asString()).startsWith("Este favorecido: 4 à mão em 2 categorias").doesNotContain("QUITANDA");
	}

	@Test
	void withoutABaseThePayeeThatNeedsARuleGetsNoSuggestionAnywhere() {
		long checking = checking("Needs Rule Bank 2");
		manualInThreeCategories(checking, "Padaria Pede Regra");
		JsonNode sameValue = pix(checking, "-10.00", today().toString(), "Padaria Pede Regra");
		JsonNode outside = pix(checking, "-50.00", today().toString(), "Padaria Pede Regra");

		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", sameValue.get("id").asLong()).ok()))
			.as("um grupo de uma só não é base").isEmpty();
		assertThat(list(api().get("/api/rules/suggestions?transactionId={id}", outside.get("id").asLong()).ok()))
			.isEmpty();
		assertThat(payeeHint("Padaria Pede Regra")).isNull();
	}

	@Test
	void dismissingNeedsRuleRemovesItFromTheReviewAndFromThePayeesList() {
		long checking = checking("Needs Rule Bank 3");
		manualWithABase(checking, "Feira Pede Regra");
		JsonNode open = pix(checking, "-11.00", today().toString(), "Feira Pede Regra");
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
		manualWithABase(checking, "Mercadinho Pede Regra");
		pix(checking, "-11.00", today().toString(), "Mercadinho Pede Regra");
		pix(checking, "-15.00", today().toString(), "Mercadinho Calmo");

		JsonNode hint = payeeHint("Mercadinho Pede Regra");

		assertThat(hint.get("signal").asString()).isEqualTo("MIXED_CATEGORIES");
		assertThat(hint.get("text").asString()).isEqualTo("4 à mão em 2 categorias diferentes nos últimos 90 dias");
		assertThat(hint.get("signature").asString()).startsWith("NEEDS_RULE:key:MERCADINHO PEDE REGRA");
		assertThat(payeeHint("Mercadinho Calmo")).isNull();
	}

	@Test
	void thePayeesListCarriesTheProposalMadeFromTheNewestOpenTransaction() {
		long checking = checking("Needs Rule Bank 5");
		long[] accounts = manualWithABase(checking, "Doceria Pede Regra");
		pix(checking, "-100.00", today().minusDays(1).toString(), "Doceria Pede Regra");
		pix(checking, "-13.00", today().toString(), "Doceria Pede Regra");

		JsonNode hint = payeeHint("Doceria Pede Regra");

		assertThat(hint.get("direction").asString()).isEqualTo("OUT");
		assertThat(hint.get("accountId").asLong()).isEqualTo(accounts[0]);
		assertThat(hint.get("amountMin").decimalValue()).isEqualByComparingTo("10");
		assertThat(hint.get("amountMax").decimalValue()).isEqualByComparingTo("14");
	}

	/** O motivo de a lista de favorecidos apontar este nome; nulo se não aponta. */
	private JsonNode payeeHint(String name) {
		JsonNode entry = list(api().get("/api/payees?limit=200").ok()).stream()
			.filter(p -> p.get("name").asString().equals(name))
			.findFirst()
			.orElseThrow();
		return entry.get("ruleHint").isNull() ? null : entry.get("ruleHint");
	}
}
