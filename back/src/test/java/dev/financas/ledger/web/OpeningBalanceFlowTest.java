package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;

/** Âncoras de saldo e o saldo de abertura que a mais antiga grava, pela API. */
class OpeningBalanceFlowTest extends LedgerFlowTest {

	@Test
	void theFirstAnchorRecordsTheOpeningBalanceAndANewFirstAnchorReplacesItWithoutDuplicating() {
		long santander = checking("Santander");
		record(santander, "-100.00", "2026-08-15");

		JsonNode first = anchor(santander, "2026-08-31", "1000.00").ok();

		assertThat(first.get("changeSetId").isNumber()).isTrue();
		assertThat(first.get("anchors").get(0).get("matches").asBoolean()).isTrue();
		// a abertura confere tudo desde o primeiro lançamento (ADR-0019)
		assertThat(first.get("coverage").get(0).get("from").asString()).isEqualTo("2026-08-15");
		JsonNode opening = opening(santander);
		assertThat(opening.get("date").asString()).isEqualTo("2026-08-15");
		assertThat(opening.get("natures").get(0).get("nature").asString()).isEqualTo("ADJUSTMENT");
		assertThat(opening.get("natures").get(0).get("amount").decimalValue()).isEqualByComparingTo("1100.00");
		assertThat(balance(santander, "2026-08-31", "POSTED")).isEqualByComparingTo("1000.00");

		anchor(santander, "2026-08-31", "1200.00").ok();

		assertThat(transactions("2026-01-01", "2026-12-31", santander)).hasSize(2);
		assertThat(opening(santander).get("natures").get(0).get("amount").decimalValue())
			.isEqualByComparingTo("1300.00");
		assertThat(list(anchors(santander).get("anchors"))).hasSize(1);
		assertThat(balance(santander, "2026-08-31", "POSTED")).isEqualByComparingTo("1200.00");

		JsonNode earlier = anchor(santander, "2026-08-01", "500.00").ok();

		assertThat(transactions("2026-01-01", "2026-12-31", santander)).hasSize(2);
		assertThat(opening(santander).get("date").asString()).isEqualTo("2026-08-01");
		assertThat(opening(santander).get("natures").get(0).get("amount").decimalValue())
			.isEqualByComparingTo("500.00");
		List<JsonNode> checks = list(earlier.get("anchors"));
		assertThat(checks).extracting(check -> check.get("matches").asBoolean()).containsExactly(true, false);
		assertThat(checks.getLast().get("computed").decimalValue()).isEqualByComparingTo("400.00");
		assertThat(checks.getLast().get("difference").decimalValue()).isEqualByComparingTo("800.00");
		assertThat(list(earlier.get("coverage"))).singleElement()
			.satisfies(range -> assertThat(range.get("to").asString()).isEqualTo("2026-08-01"));
	}

	@Test
	void anEntryBeforeTheAnchorRedoesTheOpeningInTheSameChangeSet() {
		long bradesco = checking("Bradesco");
		long poupanca = savings("Poupança Bradesco");
		record(bradesco, "-100.00", "2026-08-15");
		anchor(bradesco, "2026-08-31", "1000.00").ok();
		long openingId = opening(bradesco).get("id").asLong();

		// esquecido: um gasto antes do primeiro lançamento
		long forgotten = record(bradesco, "-50.00", "2026-08-10").get("changeSetId").asLong();

		assertThat(opening(bradesco).get("id").asLong()).as("a mesma abertura, mudada no lugar").isEqualTo(openingId);
		assertThat(opening(bradesco).get("date").asString()).isEqualTo("2026-08-10");
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("1150.00");
		assertThat(balance(bradesco, "2026-08-31", "POSTED")).isEqualByComparingTo("1000.00");

		// depois da âncora, a abertura não muda
		record(bradesco, "20.00", "2026-09-05");
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("1150.00");

		// a transferência da poupança é lançamento na conta também
		long sent = record(poupanca, "-200.00", "2026-08-20").get("transaction").get("id").asLong();
		classify(sent, bradesco).ok();
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("950.00");
		assertThat(balance(bradesco, "2026-08-31", "POSTED")).isEqualByComparingTo("1000.00");

		// desfazer o lançamento desfaz a troca da abertura; refazer a refaz
		long undone = undo(forgotten).ok().get("changeSetId").asLong();
		assertThat(opening(bradesco).get("date").asString()).isEqualTo("2026-08-15");
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("900.00");
		undo(undone).ok();
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("950.00");
		assertThat(balance(bradesco, "2026-08-31", "POSTED")).isEqualByComparingTo("1000.00");

		// o que faltava lançado: a abertura sai; desfeito, ela volta, uma só
		long missing = record(bradesco, "950.00", "2026-08-01").get("changeSetId").asLong();
		assertThat(openings(bradesco)).isEmpty();
		undo(missing).ok();
		record(bradesco, "-5.00", "2026-08-12");
		assertThat(openings(bradesco)).hasSize(1);
		assertThat(openingAmount(bradesco)).isEqualByComparingTo("955.00");
		assertThat(balance(bradesco, "2026-08-31", "POSTED")).isEqualByComparingTo("1000.00");
		assertThat(anchors(bradesco).get("anchors").get(0).get("matches").asBoolean()).isTrue();
	}

	@Test
	void undoingTheEntryThatRemovedTheOpeningAfterANewOneWasCreatedKeepsOnlyOne() {
		long inter = checking("Inter");
		anchor(inter, "2026-08-31", "-200.00").ok();
		assertThat(openings(inter)).hasSize(1);

		// o lançamento que faz a conta bater com a âncora: a abertura sai
		long matching = record(inter, "-200.00", "2026-08-10").get("changeSetId").asLong();
		assertThat(openings(inter)).isEmpty();
		// outro lançamento: uma abertura nova, com outro id
		record(inter, "100.00", "2026-08-12");
		assertThat(openings(inter)).hasSize(1);

		// desfazer o primeiro traz a abertura antiga de volta, e a conta fica com uma só
		undo(matching).ok();

		assertThat(openings(inter)).hasSize(1);
		assertThat(balance(inter, "2026-08-31", "POSTED")).isEqualByComparingTo("-200.00");
		assertThat(anchors(inter).get("anchors").get(0).get("matches").asBoolean()).isTrue();
		record(inter, "-30.00", "2026-08-14");
		assertThat(openings(inter)).hasSize(1);
		assertThat(balance(inter, "2026-08-31", "POSTED")).isEqualByComparingTo("-200.00");
	}

	@Test
	void anAnchorThatAlreadyMatchesNeedsNoOpeningBalance() {
		long nubank = checking("Nubank");
		record(nubank, "250.00", "2026-08-02");

		JsonNode anchors = anchor(nubank, "2026-08-31", "250.00").ok();

		assertThat(anchors.get("anchors").get(0).get("matches").asBoolean()).isTrue();
		assertThat(anchors.get("changeSetId").isNull()).isTrue();
		assertThat(transactions("2026-01-01", "2026-12-31", nubank)).hasSize(1);
	}

	@Test
	void theAnchorChangeSetIsNotUndoneAndTheOpeningBalanceIsNotJoined() {
		long itau = checking("Itaú");
		long other = record(itau, "300.00", "2026-08-03").get("transaction").get("id").asLong();
		long changeSet = anchor(itau, "2026-08-31", "100.00").ok().get("changeSetId").asLong();

		Response undo = undo(changeSet);
		assertThat(undo.status()).isEqualTo(409);
		assertThat(undo.body().get("message").asString()).contains("não se desfaz");

		long openingId = opening(itau).get("id").asLong();
		Response join = join(openingId, other);
		assertThat(join.status()).isEqualTo(409);
		assertThat(join.body().get("message").asString())
			.isEqualTo("O saldo de abertura é calculado pela âncora e não muda à mão");

		long market = category("Mercado da abertura");
		Response classify = classify(openingId, market);
		assertThat(classify.status()).isEqualTo(409);
		Response split = api().post(Map.of("parts", List.of(Map.of("accountId", market, "amount", "200.00"))),
				"/api/transactions/{id}/split", openingId);
		assertThat(split.status()).isEqualTo(409);
	}

	@Test
	void undoingTheCreationOfAnAccountWithAnAnchorIsRefusedWithTheReason() {
		JsonNode created = api().post(Map.of("name", "Conta com âncora", "type", "CHECKING"), "/api/accounts").ok();
		long account = created.get("account").get("id").asLong();
		anchor(account, "2026-08-31", "0.00").ok();

		Response undo = undo(created.get("changeSetId").asLong());

		assertThat(undo.status()).isEqualTo(409);
		assertThat(undo.body().get("message").asString())
			.isEqualTo("\"Conta com âncora\" já tem âncoras de saldo e não pode ser apagada");
	}

	@Test
	void anAnchorIsOnlyForATrackedAccount() {
		long market = category("Mercado");

		Response refused = anchor(market, "2026-08-31", "10.00");

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Âncora de saldo só numa conta sua acompanhada");
	}

	private Response anchor(long accountId, String date, String balance) {
		return api().post(Map.of("date", date, "balance", balance), "/api/accounts/{id}/anchors", accountId);
	}

	private JsonNode anchors(long accountId) {
		return api().get("/api/accounts/{id}/anchors", accountId).ok();
	}

	/** A transação de abertura: a que tem contrapartida em "Saldo inicial". */
	private JsonNode opening(long accountId) {
		return openings(accountId).stream().findFirst().orElseThrow();
	}

	private List<JsonNode> openings(long accountId) {
		return transactions("2026-01-01", "2026-12-31", accountId).stream()
			.filter(tx -> list(tx.get("entries")).stream()
				.anyMatch(entry -> "OPENING_BALANCE".equals(entry.get("accountSystem").asString(null))))
			.toList();
	}

	private BigDecimal openingAmount(long accountId) {
		return opening(accountId).get("natures").get(0).get("amount").decimalValue();
	}
}
