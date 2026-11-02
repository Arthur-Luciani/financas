package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class OrderMatchingTest {

	private static ReadOrder read(String messageId, String total, String installment, String date) {
		Order order = new Order("Mercado Livre", null, LocalDate.parse(date), new BigDecimal(total),
				installment == null ? null : new BigDecimal(installment), List.of("Fone"));
		return new ReadOrder(order, "mercado-livre", messageId);
	}

	@Test
	void anOrderNeedsAPositiveTotalWithTwoDecimals() {
		for (String total : List.of("0.00", "-1.00", "10.5", "10.123")) {
			assertThatThrownBy(() -> new Order("Loja", null, LocalDate.parse("2026-10-01"), new BigDecimal(total), null,
					List.of("Item"))).isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> new Order(" ", null, LocalDate.parse("2026-10-01"), new BigDecimal("1.00"), null,
				List.of("Item"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Order("Loja", null, LocalDate.parse("2026-10-01"), new BigDecimal("1.00"), null,
				List.of(" "))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theTotalMatches() {
		var outcome = OrderMatching.match(new BigDecimal("42.90"), List.of(read("<a>", "42.90", null, "2026-09-30")));
		assertThat(outcome).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void theInstallmentMatches() {
		var outcome = OrderMatching.match(new BigDecimal("99.90"),
				List.of(read("<a>", "299.70", "99.90", "2026-10-12")));
		assertThat(outcome).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void noOrderWithThatValueIsNothing() {
		assertThat(OrderMatching.match(new BigDecimal("10.00"), List.of(read("<a>", "42.90", null, "2026-09-30"))))
			.isEqualTo(new SearchOutcome.Nothing());
		assertThat(OrderMatching.match(new BigDecimal("10.00"), List.of())).isEqualTo(new SearchOutcome.Nothing());
	}

	@Test
	void twoValidOrdersAreAmbiguous() {
		var outcome = OrderMatching.match(new BigDecimal("42.90"),
				List.of(read("<a>", "42.90", null, "2026-09-30"), read("<b>", "42.90", null, "2026-09-29")));
		assertThat(outcome).isEqualTo(new SearchOutcome.Ambiguous());
	}

	@Test
	void theSameMessageTwiceCountsOnce() {
		var outcome = OrderMatching.match(new BigDecimal("42.90"),
				List.of(read("<a>", "42.90", null, "2026-09-30"), read("<a>", "42.90", null, "2026-09-30")));
		assertThat(outcome).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void theSameOrderForTwoTransactionsStaysWithTheClosestDate() {
		var found = new SearchOutcome.Found(read("<a>", "42.90", null, "2026-09-30"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-25"), found),
				new Claim(2, LocalDate.parse("2026-09-30"), found)));
		assertThat(resolved.get(0)).isEqualTo(new SearchOutcome.Ambiguous());
		assertThat(resolved.get(1)).isEqualTo(found);
	}

	@Test
	void theSameDistanceMakesAllAmbiguous() {
		var found = new SearchOutcome.Found(read("<a>", "42.90", null, "2026-09-30"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-29"), found),
				new Claim(2, LocalDate.parse("2026-10-01"), found)));
		assertThat(resolved).containsOnly(new SearchOutcome.Ambiguous());
	}

	@Test
	void whatIsNotContestedStays() {
		var found = new SearchOutcome.Found(read("<a>", "42.90", null, "2026-09-30"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-29"), found),
				new Claim(2, LocalDate.parse("2026-09-29"), new SearchOutcome.Nothing())));
		assertThat(resolved).containsExactly(found, new SearchOutcome.Nothing());
	}

	private static Order withItems(String... items) {
		return new Order("Loja", null, LocalDate.parse("2026-10-01"), new BigDecimal("10.00"), null, List.of(items));
	}

	@Test
	void theNameIsTheItemAndWithManyTheFirstAndTheCount() {
		assertThat(withItems("Fone de ouvido com fio").name()).contains("Fone de ouvido com fio");
		assertThat(withItems("Fone", "Capa", "Cabo").name()).contains("Fone e mais 2");
	}

	@Test
	void aLongNameIsCutInTheItemAndTheSuffixStaysWhole() {
		String longItem = "a".repeat(80);
		assertThat(withItems(longItem).name()).hasValue("a".repeat(60));
		String name = withItems(longItem, "b").name().orElseThrow();
		assertThat(name).hasSize(60).endsWith(" e mais 1");
		assertThat(name).startsWith("a".repeat(60 - " e mais 1".length()));
	}

	@Test
	void whitespaceInsideTheItemCollapsesToOneSpace() {
		assertThat(withItems("Fone  de\n ouvido").name()).contains("Fone de ouvido");
	}

	@Test
	void anOrderWithoutItemsHasNoName() {
		assertThat(withItems().name()).isEmpty();
	}
}
