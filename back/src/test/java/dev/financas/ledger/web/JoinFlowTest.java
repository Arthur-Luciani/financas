package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** Juntar duas transações (transferência), separar e desfazer, pela API. */
class JoinFlowTest extends LedgerFlowTest {

	@Test
	void twoEntriesJoinedAsATransferThenSeparatedThenTheSeparationUndone() {
		long checking = checking("Santander");
		long savings = savings("Poupança");
		JsonNode out = record(checking, "-500.00", "2026-08-10").get("transaction");
		JsonNode in = record(savings, "500.00", "2026-08-11").get("transaction");
		long outId = out.get("id").asLong();
		long inId = in.get("id").asLong();

		JsonNode joined = join(outId, inId).ok().get("transaction");

		assertThat(joined.get("id").asLong()).isEqualTo(outId);
		assertThat(joined.get("pending").asBoolean()).isFalse();
		assertThat(joined.get("natures").get(0).get("nature").asString()).isEqualTo("TRANSFER");
		assertThat(counterAccounts(joined)).isEmpty();
		assertThat(entryIds(joined)).containsExactly(entryIds(out).getFirst(), entryIds(in).getFirst());
		assertThat(find(inId).status()).isEqualTo(404);
		assertThat(balance(checking, "2026-08-31", "POSTED")).isEqualByComparingTo("-500.00");
		assertThat(balance(savings, "2026-08-31", "POSTED")).isEqualByComparingTo("500.00");

		JsonNode separated = separate(outId).ok();
		List<JsonNode> parts = list(separated.get("transactions"));

		assertThat(parts).hasSize(2).allSatisfy(part -> assertThat(part.get("pending").asBoolean()).isTrue());
		assertThat(parts.getFirst().get("id").asLong()).isEqualTo(outId);
		assertThat(entryIds(parts.getFirst()).getFirst()).isEqualTo(entryIds(out).getFirst());
		assertThat(entryIds(parts.getLast()).getFirst()).isEqualTo(entryIds(in).getFirst());
		long newPart = parts.getLast().get("id").asLong();

		undo(separated.get("changeSetId").asLong()).ok();

		assertThat(entryIds(transaction(outId))).isEqualTo(entryIds(joined));
		assertThat(find(newPart).status()).isEqualTo(404);
		assertThat(transaction(outId).get("natures").get(0).get("nature").asString()).isEqualTo("TRANSFER");
	}

	@Test
	void undoingTheJoinBringsBothBackWithTheSameEntryIds() {
		long checking = checking("Itaú");
		long savings = savings("Reserva");
		JsonNode out = record(checking, "-200.00", "2026-08-12").get("transaction");
		JsonNode in = record(savings, "200.00", "2026-08-12").get("transaction");
		long outId = out.get("id").asLong();
		long inId = in.get("id").asLong();
		long changeSet = join(outId, inId).ok().get("changeSetId").asLong();

		undo(changeSet).ok();

		assertThat(transaction(outId).get("pending").asBoolean()).isTrue();
		// a entrada voltou como estava antes de juntar: o automático da classificação a pôs em Receitas
		assertThat(transaction(inId).get("source").asString()).isEqualTo("AUTO");
		assertThat(transaction(inId)).isEqualTo(in);
		assertThat(entryIds(transaction(outId))).isEqualTo(entryIds(out));
		assertThat(entryIds(transaction(inId))).isEqualTo(entryIds(in));
		assertThat(transactions("2026-08-12", "2026-08-12", null)).hasSize(2);
	}

	@Test
	void transactionsThatDoNotCancelOutAreNotJoined() {
		long checking = checking("Inter");
		long savings = savings("Cofrinho");
		long out = record(checking, "-100.00", "2026-08-13").get("transaction").get("id").asLong();
		long in = record(savings, "90.00", "2026-08-13").get("transaction").get("id").asLong();

		var refused = join(out, in);

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("code").asString()).isEqualTo("INVALID");
		assertThat(refused.body().get("message").asString()).isEqualTo("As transações não se anulam: juntas somam -10.00");
		assertThat(find(in).status()).isEqualTo(200);
	}
}
