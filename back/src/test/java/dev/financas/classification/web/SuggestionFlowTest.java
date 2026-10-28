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
}
