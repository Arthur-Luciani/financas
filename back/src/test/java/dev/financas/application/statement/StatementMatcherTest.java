package dev.financas.application.statement;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.domain.statement.StatementLine;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

class StatementMatcherTest {

	@Test
	void sameCountMatchesByPosition() {
		List<Transaction> existing = List.of(tx(1, 0, "03", "-50.00", "MERCADO"), tx(2, 1, "05", "-100.00", "PESSOA"));
		List<StatementLine> lines = List.of(line("03", "-50.00", "MERCADO"), line("05", "-100.00", "OUTRA PESSOA"));

		StatementMatcher.Plan plan = StatementMatcher.match(existing, lines);

		assertThat(plan.kept()).extracting(k -> k.transaction().id()).containsExactly(1L, 2L);
		assertThat(plan.kept().get(0).changed()).isFalse();
		assertThat(plan.kept().get(1).changed()).isTrue();
		assertThat(plan.added()).isEmpty();
		assertThat(plan.removed()).isEmpty();
	}

	@Test
	void missingLineIsAddedAndTheRestKeepsItsTransaction() {
		// a leitura antiga perdeu a linha do dia 04: as outras casam por data, valor e favorecido
		List<Transaction> existing = List.of(tx(1, 0, "03", "-50.00", "MERCADO"), tx(2, 1, "05", "-100.00", "PESSOA"));
		List<StatementLine> lines = List.of(line("03", "-50.00", "MERCADO"), line("04", "-9.90", "PADARIA"),
				line("05", "-100.00", "PESSOA"));

		StatementMatcher.Plan plan = StatementMatcher.match(existing, lines);

		assertThat(plan.kept()).extracting(k -> k.transaction().id() + "@" + k.index()).containsExactly("1@0", "2@2");
		assertThat(plan.kept().get(1).changed()).isTrue(); // mudou de posicao
		assertThat(plan.added()).containsExactly(1);
		assertThat(plan.removed()).isEmpty();
	}

	@Test
	void extraLineIsRemoved() {
		List<Transaction> existing = List.of(tx(1, 0, "03", "-50.00", "MERCADO"), tx(9, 1, "03", "-1.00", "LIXO"),
				tx(2, 2, "05", "-100.00", "PESSOA"));
		List<StatementLine> lines = List.of(line("03", "-50.00", "MERCADO"), line("05", "-100.00", "PESSOA"));

		StatementMatcher.Plan plan = StatementMatcher.match(existing, lines);

		assertThat(plan.removed()).extracting(Transaction::id).containsExactly(9L);
		assertThat(plan.kept()).extracting(k -> k.transaction().id()).containsExactly(1L, 2L);
	}

	private static Transaction tx(long id, int sequence, String day, String amount, String counterparty) {
		return Transaction.reconstruct(id, 1, sequence, LocalDate.parse("2026-08-" + day), null,
				TransactionKind.DEBIT_CARD, "DEBITO", counterparty, null, new BigDecimal(amount), null, null, false, null,
				null, null, Instant.now());
	}

	private static StatementLine line(String day, String amount, String counterparty) {
		return new StatementLine(LocalDate.parse("2026-08-" + day), TransactionKind.DEBIT_CARD, "DEBITO", counterparty,
				null, null, new BigDecimal(amount), null, null);
	}
}
