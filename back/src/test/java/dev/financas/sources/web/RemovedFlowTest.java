package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * O que some da fonte é marcado como removido, não apagado, e volta se reaparecer (o Pluggy avisa
 * que pode acontecer). Sumir de uma transação juntada é avisado.
 */
class RemovedFlowTest extends SourcesFlowTest {

	/** Os testes da classe compartilham o banco: cada um começa com o Pluggy das fixtures. */
	@AfterEach
	void backToTheFixtures() {
		PLUGGY.reset();
	}

	@Test
	void whatDisappearsIsRemovedAndComesBack() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		long transactionId = transactionOf(accountId, 5).get("id").asLong();
		BigDecimal opening = opening(accountId);

		PLUGGY.transactions(fixturesWithout(5));
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:00:00Z"));
		JsonNode removed = sync(connectionId);

		assertThat(removed.get("removed").asInt()).isEqualTo(1);
		assertThat(removed.get("removedFromJoined")).isEmpty();
		JsonNode tx = api().get("/api/transactions/{id}", transactionId).ok();
		assertThat(list(tx.get("entries"))).allSatisfy(e -> assertThat(e.get("status").asString()).isEqualTo("REMOVED"));
		// o removido sai do saldo calculado; a âncora de 08/10 (fato da fonte) continua valendo, e a
		// abertura, recalculada por ela, absorve a diferença
		assertThat(opening(accountId)).isEqualByComparingTo(opening.subtract(new BigDecimal("55.00")));
		assertThat(balance(accountId, "2026-10-08")).isEqualByComparingTo("5234.56");
		assertThat(sync(connectionId).get("removed").asInt()).as("remover de novo não muda nada").isZero();

		PLUGGY.transactions(PluggyFixtures.transactions());
		JsonNode back = sync(connectionId);

		assertThat(back.get("revised").asInt()).isEqualTo(1);
		assertThat(back.get("created").asInt()).isZero();
		JsonNode again = api().get("/api/transactions/{id}", transactionId).ok();
		assertThat(list(again.get("entries"))).allSatisfy(e -> assertThat(e.get("status").asString()).isEqualTo("POSTED"));
		assertThat(opening(accountId)).isEqualByComparingTo(opening);
	}

	/** O valor do saldo de abertura da conta (o lançamento de fato contra "Saldo inicial"). */
	private BigDecimal opening(long accountId) {
		return transactions(accountId).stream()
			.filter(tx -> list(tx.get("entries")).stream()
				.anyMatch(e -> "OPENING_BALANCE".equals(e.path("accountSystem").asString(null))))
			.map(tx -> list(tx.get("entries")).getFirst().get("amount").decimalValue())
			.findFirst()
			.orElseThrow();
	}

	@Test
	void aFactRemovedFromAJoinedTransactionIsWarned() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		long refundEntry = factOf(accountId, 9).get("id").asLong();

		PLUGGY.transactions(fixturesWithout(9));
		JsonNode result = sync(connectionId);

		assertThat(result.get("removed").asInt()).isEqualTo(1);
		assertThat(list(result.get("removedFromJoined"))).extracting(JsonNode::asLong).containsExactly(refundEntry);
	}
}
