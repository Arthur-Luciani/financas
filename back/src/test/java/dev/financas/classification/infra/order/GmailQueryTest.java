package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class GmailQueryTest {

	private static final LocalDate FROM = LocalDate.parse("2026-09-25");

	private static final LocalDate TO = LocalDate.parse("2026-10-01");

	@Test
	void theValueWithACommaAndTheWindowOfDates() {
		assertThat(GmailQuery.of(new BigDecimal("52.74"), FROM, TO))
			.isEqualTo("\"52,74\" after:2026/09/25 before:2026/10/02");
	}

	@Test
	void fromAThousandItAlsoTriesThePointedSpelling() {
		assertThat(GmailQuery.of(new BigDecimal("1169.99"), FROM, TO))
			.isEqualTo("(\"1.169,99\" OR \"1169,99\") after:2026/09/25 before:2026/10/02");
		assertThat(GmailQuery.of(new BigDecimal("12345.60"), FROM, TO)).startsWith("(\"12.345,60\" OR \"12345,60\")");
		assertThat(GmailQuery.of(new BigDecimal("1000.00"), FROM, TO)).startsWith("(\"1.000,00\" OR \"1000,00\")");
	}

	@Test
	void belowAThousandThereIsNoPoint() {
		assertThat(GmailQuery.of(new BigDecimal("999.99"), FROM, TO)).startsWith("\"999,99\" after");
	}
}
