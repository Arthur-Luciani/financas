package dev.financas.classification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class StampTest {

	private static final Instant CREATED = Instant.parse("2026-10-01T12:00:00Z");

	private static final Instant CHANGED = Instant.parse("2026-10-20T12:00:00Z");

	@Test
	void bornWithBothDatesEqualAndAChangeMovesOnlyTheSecond() {
		Stamp born = Stamp.createdAt(CREATED);

		assertThat(born).isEqualTo(new Stamp(CREATED, CREATED));
		assertThat(Stamp.changed(born, CHANGED)).isEqualTo(new Stamp(CREATED, CHANGED));
	}

	@Test
	void whatCameBeforeTheDatesGetsOnlyTheChange() {
		assertThat(Stamp.changed(null, CHANGED)).isEqualTo(new Stamp(null, CHANGED));
	}

	@Test
	void theChangeIsNeverBeforeTheCreation() {
		assertThatThrownBy(() -> new Stamp(CHANGED, CREATED)).isInstanceOf(IllegalArgumentException.class);
		assertThat(Stamp.changed(Stamp.createdAt(CHANGED), CREATED)).isEqualTo(Stamp.createdAt(CHANGED));
	}
}
