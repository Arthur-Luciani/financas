package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class SearchWindowTest {

	private static final LocalDate SEPT = LocalDate.parse("2026-09-15");

	@Test
	void movingBackRaises() {
		SearchWindow moved = new SearchWindow(SEPT).moveTo(LocalDate.parse("2026-08-25"));

		assertThat(moved.since()).isEqualTo(LocalDate.parse("2026-08-25"));
		assertThat(moved.events()).containsExactly(new EmailSinceMovedBack(SEPT, LocalDate.parse("2026-08-25")));
	}

	@Test
	void movingForwardOrStayingRaisesNothing() {
		assertThat(new SearchWindow(SEPT).moveTo(LocalDate.parse("2026-09-20")).events()).isEmpty();
		assertThat(new SearchWindow(SEPT).moveTo(SEPT).events()).isEmpty();
	}

	@Test
	void configuringForTheFirstTimeRaisesWithNoBefore() {
		SearchWindow configured = new SearchWindow(null).moveTo(SEPT);

		assertThat(configured.events()).containsExactly(new EmailSinceMovedBack(null, SEPT));
	}

	@Test
	void theEqualsIgnoresTheEvents() {
		assertThat(new SearchWindow(null).moveTo(SEPT)).isEqualTo(new SearchWindow(SEPT));
	}
}
