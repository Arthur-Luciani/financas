package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class OrderMatchingTest {

	private static ReadOrder read(String messageId, String date, String... items) {
		return new ReadOrder(new Order(LocalDate.parse(date), List.of(items)), "modelo", messageId);
	}

	@Test
	void anOrderNeedsAtLeastOneItemWithText() {
		assertThatThrownBy(() -> new Order(LocalDate.parse("2026-10-01"), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Order(LocalDate.parse("2026-10-01"), List.of(" ")))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void noOrderIsNothing() {
		assertThat(OrderMatching.match(List.of())).isEqualTo(new SearchOutcome.Nothing());
	}

	@Test
	void oneOrderIsFound() {
		var only = read("<a>", "2026-09-30", "Fone");
		assertThat(OrderMatching.match(List.of(only))).isEqualTo(new SearchOutcome.Found(only));
	}

	@Test
	void severalEmailsOfTheSameOrderWithTheSameNameStayWithTheOldest() {
		var oldest = read("<b>", "2026-09-28", "Fone");
		var outcome = OrderMatching.match(List.of(read("<a>", "2026-09-30", "Fone"), oldest, read("<c>", "2026-09-29", "Fone")));
		assertThat(outcome).isEqualTo(new SearchOutcome.Found(oldest));
	}

	@Test
	void aTieOnTheDateStaysWithTheSmallestMessageId() {
		var first = read("<a>", "2026-09-30", "Fone");
		var outcome = OrderMatching.match(List.of(read("<b>", "2026-09-30", "Fone"), first));
		assertThat(outcome).isEqualTo(new SearchOutcome.Found(first));
	}

	@Test
	void differentNamesAreAmbiguous() {
		var outcome = OrderMatching.match(List.of(read("<a>", "2026-09-30", "Fone"), read("<b>", "2026-09-29", "Capa")));
		assertThat(outcome).isEqualTo(new SearchOutcome.Ambiguous());
	}

	@Test
	void theSameMessageTwiceCountsOnce() {
		var outcome = OrderMatching.match(List.of(read("<a>", "2026-09-30", "Fone"), read("<a>", "2026-09-30", "Fone")));
		assertThat(outcome).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void theSameOrderForTwoTransactionsStaysWithTheClosestDate() {
		var found = new SearchOutcome.Found(read("<a>", "2026-09-30", "Fone"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-25"), found),
				new Claim(2, LocalDate.parse("2026-09-30"), found)));
		assertThat(resolved.get(0)).isEqualTo(new SearchOutcome.Ambiguous());
		assertThat(resolved.get(1)).isEqualTo(found);
	}

	@Test
	void theSameDistanceMakesAllAmbiguous() {
		var found = new SearchOutcome.Found(read("<a>", "2026-09-30", "Fone"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-29"), found),
				new Claim(2, LocalDate.parse("2026-10-01"), found)));
		assertThat(resolved).containsOnly(new SearchOutcome.Ambiguous());
	}

	@Test
	void whatIsNotContestedStays() {
		var found = new SearchOutcome.Found(read("<a>", "2026-09-30", "Fone"));
		var resolved = OrderMatching.resolve(List.of(new Claim(1, LocalDate.parse("2026-09-29"), found),
				new Claim(2, LocalDate.parse("2026-09-29"), new SearchOutcome.Nothing())));
		assertThat(resolved).containsExactly(found, new SearchOutcome.Nothing());
	}

	private static Order withItems(String... items) {
		return new Order(LocalDate.parse("2026-10-01"), List.of(items));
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
}
