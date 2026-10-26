package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Mudar o cadastro não reclassifica o que já está classificado (ADR-0033, item 3; #259): as pendentes vão
 * direto, as já classificadas ficam, salvo a pedido ("aplicar também", o {@code adopt} da correção), e a
 * prévia as lista à parte.
 */
class ClassifiedStaysFlowTest extends ClassificationFlowTest {

	@Test
	void aNewRuleTakesThePendingOneAndTheClassifiedOneOnlyIfAsked() {
		long checking = checking("Itaú");
		long market = category("Mercado");
		long greens = category("Hortifruti");
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Feira Livre", "counterAccountId", market)).ok();
		JsonNode classified = pix(checking, "-30.00", "2026-08-02", "Feira Livre");
		JsonNode pendingOne = pix(checking, "-12.00", "2026-08-03", "Feira Central");
		JsonNode other = pix(checking, "-14.00", "2026-08-04", "Feira Central");
		assertThat(counterAccount(classified)).isEqualTo(market);
		assertThat(pending(pendingOne)).isTrue();

		Map<String, Object> rule = new HashMap<>(Map.of("scope", "RULE", "accountId", greens, "rule",
				Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "Feira")));
		JsonNode preview = previewCorrection(pendingOne.get("id").asLong(), rule);

		assertThat(list(preview.get("changes"))).extracting(change -> change.get("transactionId").asLong())
			.containsExactlyInAnyOrder(pendingOne.get("id").asLong(), other.get("id").asLong());
		assertThat(list(preview.get("classified"))).singleElement().satisfies(change -> {
			assertThat(change.get("transactionId").asLong()).isEqualTo(classified.get("id").asLong());
			assertThat(change.get("accountBefore").asLong()).isEqualTo(market);
			assertThat(change.get("accountAfter").asLong()).isEqualTo(greens);
		});

		long batch = correct(pendingOne.get("id").asLong(), rule).ok().get("batchId").asLong();

		assertThat(counterAccount(transaction(pendingOne.get("id").asLong()))).isEqualTo(greens);
		assertThat(counterAccount(transaction(other.get("id").asLong()))).isEqualTo(greens);
		assertThat(counterAccount(transaction(classified.get("id").asLong()))).isEqualTo(market);

		undo(batch).ok();
		rule.put("adopt", Set.of(classified.get("id").asLong()));
		correct(pendingOne.get("id").asLong(), rule).ok();

		JsonNode adopted = transaction(classified.get("id").asLong());
		assertThat(counterAccount(adopted)).isEqualTo(greens);
		assertThat(adopted.get("source").asString()).isEqualTo("RULE");
	}

	@Test
	void editingSwitchingOffAndDeletingARuleLeaveWhatItClassified() {
		long checking = checking("Inter");
		long transport = category("Transporte");
		long hobbies = category("Lazer");
		long ruleId = createRule(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber", "counterAccountId",
				transport)).ok().get("rule").get("id").asLong();
		JsonNode ride = pix(checking, "-18.90", "2026-08-06", "Uber do Brasil Tecnologia");
		assertThat(counterAccount(ride)).isEqualTo(transport);

		api().put(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber", "counterAccountId", hobbies),
				"/api/rules/{id}", ruleId).ok();

		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);
		// a regra agora dá outra conta: a corrida ficou e não a segue mais
		assertThat(resolution(ride.get("id").asLong()).get("accountRuleId").isNull()).isTrue();
		assertThat(counterAccount(pix(checking, "-21.00", "2026-08-07", "Uber do Brasil Tecnologia")))
			.isEqualTo(hobbies);

		api().put(Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "uber", "counterAccountId", hobbies,
				"enabled", false), "/api/rules/{id}", ruleId).ok();
		assertThat(counterAccount(transaction(ride.get("id").asLong()))).isEqualTo(transport);

		api().delete("/api/rules/{id}", ruleId).ok();
		JsonNode left = transaction(ride.get("id").asLong());
		assertThat(counterAccount(left)).isEqualTo(transport);
		assertThat(left.get("source").asString()).isEqualTo("RULE");
	}

	@Test
	void aDefaultFromTheSidebarLeavesTheClassifiedOnesOfThePayeeUnlessAsked() {
		long checking = checking("Nubank");
		long people = category("Pessoas");
		long sport = category("Esporte");
		JsonNode first = pixToPerson(checking, "-55.00", "2026-08-04", "Beltrano Augusto");
		long payee = api().post(Map.of("transactionId", first.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().put(new HashMap<>(Map.of("defaultAccountId", people)), "/api/payees/{id}", payee).ok();
		JsonNode second = pixToPerson(checking, "-60.00", "2026-08-11", "Beltrano Augusto");
		JsonNode third = pixToPerson(checking, "-65.00", "2026-08-18", "Beltrano Augusto");
		assertThat(counterAccount(transaction(first.get("id").asLong()))).isEqualTo(people);
		assertThat(counterAccount(second)).isEqualTo(people);

		Map<String, Object> always = new HashMap<>(Map.of("scope", "PAYEE", "accountId", sport));
		JsonNode preview = previewCorrection(first.get("id").asLong(), always);
		assertThat(list(preview.get("changes"))).extracting(change -> change.get("transactionId").asLong())
			.containsExactly(first.get("id").asLong());
		assertThat(list(preview.get("classified"))).extracting(change -> change.get("transactionId").asLong())
			.containsExactly(third.get("id").asLong(), second.get("id").asLong());

		always.put("adopt", Set.of(third.get("id").asLong()));
		correct(first.get("id").asLong(), always).ok();

		assertThat(counterAccount(transaction(first.get("id").asLong()))).isEqualTo(sport);
		assertThat(counterAccount(transaction(second.get("id").asLong()))).isEqualTo(people);
		assertThat(counterAccount(transaction(third.get("id").asLong()))).isEqualTo(sport);
		assertThat(counterAccount(pixToPerson(checking, "-70.00", "2026-08-25", "Beltrano Augusto"))).isEqualTo(sport);
	}

	@Test
	void theResolutionTellsTheDefaultOfTodayToTheOneThatStayedInTheOldOne() {
		long checking = checking("Original");
		long people = category("Família");
		long sport = category("Academia");
		JsonNode first = pixToPerson(checking, "-55.00", "2026-08-04", "Ciclano Prado");
		long payee = api().post(Map.of("transactionId", first.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().put(new HashMap<>(Map.of("defaultAccountId", people)), "/api/payees/{id}", payee).ok();
		JsonNode stayed = pixToPerson(checking, "-60.00", "2026-08-11", "Ciclano Prado");

		api().put(new HashMap<>(Map.of("defaultAccountId", sport)), "/api/payees/{id}", payee).ok();

		assertThat(counterAccount(transaction(stayed.get("id").asLong()))).isEqualTo(people);
		assertThat(resolution(stayed.get("id").asLong()).get("payeeDefaultAccountId").asLong()).isEqualTo(sport);
		JsonNode unknown = pix(checking, "-9.00", "2026-08-12", "Banca da Esquina");
		assertThat(resolution(unknown.get("id").asLong()).get("payeeDefaultAccountId").isNull()).isTrue();
	}

	@Test
	void applyingAlsoWithoutChangingTheRuleClassifiesWhatWasAskedAndKeepsThisOne() {
		long checking = checking("Banco Azul");
		long market = category("Mercadinho");
		long greens = category("Verdurão");
		JsonNode classified = pix(checking, "-30.00", "2026-08-02", "Quitanda Boa");
		correct(classified.get("id").asLong(), Map.of("scope", "RULE", "accountId", market, "rule",
				Map.of("counterpartyOp", "IS", "counterpartyText", "Quitanda Boa"))).ok();
		JsonNode origin = pix(checking, "-12.00", "2026-08-03", "Quitanda Central");
		correct(origin.get("id").asLong(), Map.of("scope", "RULE", "accountId", greens, "rule",
				Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "Quitanda"))).ok();
		assertThat(counterAccount(transaction(classified.get("id").asLong()))).isEqualTo(market);

		// a mesma regra, de novo, só para aplicar também à que ficou
		correct(origin.get("id").asLong(), Map.of("scope", "RULE", "accountId", greens, "adopt",
				Set.of(classified.get("id").asLong()), "rule",
				Map.of("counterpartyOp", "CONTAINS", "counterpartyText", "Quitanda"))).ok();

		assertThat(counterAccount(transaction(origin.get("id").asLong()))).isEqualTo(greens);
		assertThat(counterAccount(transaction(classified.get("id").asLong()))).isEqualTo(greens);
	}

	@Test
	void joiningANameToAPayeeLeavesTheClassifiedOnesOfThatNameAndTheNextOnesFollowIt() {
		long checking = checking("Caixa");
		long bakery = category("Padaria");
		JsonNode first = pix(checking, "-8.00", "2026-08-02", "Padaria Sol");
		JsonNode other = pix(checking, "6.00", "2026-08-03", "Padaria Sol Filial");
		assertThat(other.get("source").asString()).isEqualTo("AUTO");
		long payee = api().post(Map.of("transactionId", first.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().put(new HashMap<>(Map.of("defaultAccountId", bakery)), "/api/payees/{id}", payee).ok();

		api().post(Map.of("name", "Padaria Sol Filial"), "/api/payees/{id}/merge", payee).ok();

		// o que já foi classificado fica (ADR-0036: sem exceção da identidade); a próxima do nome juntado segue o padrão
		assertThat(counterAccount(transaction(other.get("id").asLong()))).isEqualTo(systemAccount("INCOME"));
		assertThat(counterAccount(pix(checking, "-4.00", "2026-08-09", "Padaria Sol Filial"))).isEqualTo(bakery);
	}
}
