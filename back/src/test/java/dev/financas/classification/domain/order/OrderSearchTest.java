package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class OrderSearchTest {

	private static SearchOutcome found(String messageId, String... items) {
		return new SearchOutcome.Found(
				new ReadOrder(new Order(LocalDate.parse("2026-09-30"), List.of(items)), "modelo", messageId));
	}

	@Test
	void foundRaisesOrderFoundWithTheItemsAndTheMessage() {
		OrderSearch search = OrderSearch.of(7, found("<a>", "Fone"));

		assertThat(search.events()).containsExactly(new OrderFound(7L, List.of("Fone"), "<a>"));
	}

	@Test
	void nothingAndAmbiguousRaiseNothing() {
		assertThat(OrderSearch.of(7, new SearchOutcome.Nothing()).events()).isEmpty();
		assertThat(OrderSearch.of(7, new SearchOutcome.Ambiguous()).events()).isEmpty();
	}

	@Test
	void foundAgainWithTheSameOrderRaisesNothingNew() {
		OrderSearch loaded = new OrderSearch(7, found("<a>", "Fone"), false);

		assertThat(loaded.record(found("<a>", "Fone")).events()).isEmpty();
	}

	@Test
	void foundWithAnotherOrderOrAfterNothingRaises() {
		assertThat(new OrderSearch(7, found("<a>", "Fone"), false).record(found("<b>", "Mouse")).events()).hasSize(1);
		assertThat(new OrderSearch(7, new SearchOutcome.Nothing(), false).record(found("<a>", "Fone")).events())
			.hasSize(1);
	}

	@Test
	void theEqualsIgnoresTheEvents() {
		OrderSearch raised = OrderSearch.of(7, found("<a>", "Fone"));
		OrderSearch loaded = new OrderSearch(7, found("<a>", "Fone"), false);

		assertThat(raised).isEqualTo(loaded).hasSameHashCodeAs(loaded);
		assertThat(raised.markNamed()).isNotEqualTo(loaded);
		assertThat(raised.markNamed().named()).isTrue();
	}
}
