package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.Channel;

class KindChannelsTest {

	@ParameterizedTest
	@CsvSource({ "DEBIT_CARD, DEBIT", "PIX_SENT, PIX", "PIX_RECEIVED, PIX", "PIX_RETURNED, REVERSAL",
			"TRANSFER_SENT, TED", "TRANSFER_RECEIVED, TED", "BILL_PAYMENT, BOLETO", "INVESTMENT_YIELD, YIELD",
			"OTHER, OTHER", "ALGO_NOVO, OTHER" })
	void eachOldKindBecomesAChannel(String kind, Channel channel) {
		assertThat(KindChannels.of(Set.of(kind)).channels()).containsExactly(channel);
	}

	@Test
	void aKindOfOneDirectionAlsoGivesTheDirection() {
		KindChannels translation = KindChannels.of(Set.of("PIX_SENT"));

		assertThat(translation.channels()).containsExactly(Channel.PIX);
		assertThat(translation.direction()).isEqualTo(Direction.OUT);
	}

	@Test
	void kindsOfBothDirectionsGiveNoDirection() {
		KindChannels translation = KindChannels.of(Set.of("PIX_SENT", "PIX_RECEIVED"));

		assertThat(translation.channels()).containsExactly(Channel.PIX);
		assertThat(translation.direction()).isNull();
	}

	@Test
	void aKindOfAnyDirectionGivesNoDirection() {
		assertThat(KindChannels.of(Set.of("DEBIT_CARD")).direction()).isNull();
		assertThat(KindChannels.of(Set.of("PIX_SENT", "DEBIT_CARD")).direction()).isNull();
	}

	@Test
	void noKindsIsNoCondition() {
		KindChannels translation = KindChannels.of(Set.of());

		assertThat(translation.channels()).isEmpty();
		assertThat(translation.direction()).isNull();
	}
}
