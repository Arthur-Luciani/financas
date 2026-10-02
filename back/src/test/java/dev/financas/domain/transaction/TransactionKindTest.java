package dev.financas.domain.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class TransactionKindTest {

	@Test
	void signMustAgreeWithTheKind() {
		assertThat(TransactionKind.PIX_SENT.accepts(new BigDecimal("-55.00"))).isTrue();
		assertThat(TransactionKind.PIX_SENT.accepts(new BigDecimal("55.00"))).isFalse();
		assertThat(TransactionKind.TRANSFER_RECEIVED.accepts(new BigDecimal("-10.00"))).isFalse();
		assertThat(TransactionKind.INVESTMENT_YIELD.accepts(BigDecimal.ZERO)).isTrue();
		// estorno no debito entra dinheiro; "outro" pode ser qualquer coisa
		assertThat(TransactionKind.DEBIT_CARD.accepts(new BigDecimal("30.00"))).isTrue();
		assertThat(TransactionKind.OTHER.accepts(new BigDecimal("-1.00"))).isTrue();
	}

	@Test
	void transactionRefusesAnIncoherentSign() {
		assertThatThrownBy(() -> Transaction.reconstruct(1L, 1, 0, LocalDate.of(2026, 8, 5), null,
				TransactionKind.PIX_SENT, "PIX ENVIADO", "Beltrano", null, new BigDecimal("55.00"), null, null, false,
				null, null, null, Instant.now()))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("PIX_SENT");
	}
}
