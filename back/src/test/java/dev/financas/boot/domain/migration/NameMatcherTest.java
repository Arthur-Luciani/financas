package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.migration.NameMatcher.Candidate;
import dev.financas.boot.domain.migration.NameMatcher.Reason;
import dev.financas.boot.domain.migration.NameMatcher.Result;

class NameMatcherTest {

	private static final LocalDate DAY = LocalDate.of(2026, 9, 10);

	@Test
	void theSameAmountOnTheSameDayMatches() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-87.40", "MERCADO")),
				List.of(candidate(10, DAY, "-87.40", "MERCADO BOM PRECO")));

		assertThat(result.matches()).containsEntry(1L, candidate(10, DAY, "-87.40", "MERCADO BOM PRECO"));
		assertThat(result.unmatched()).isEmpty();
	}

	@Test
	void upToThreeDaysApartStillMatches() {
		Result result = NameMatcher.match(
				List.of(old(1, DAY, "-10.00", "A"), old(2, DAY, "-20.00", "B"), old(3, DAY, "-30.00", "C")),
				List.of(candidate(10, DAY.plusDays(1), "-10.00", "X"), candidate(20, DAY.minusDays(2), "-20.00", "Y"),
						candidate(30, DAY.plusDays(3), "-30.00", "Z")));

		assertThat(result.matches()).containsOnlyKeys(1L, 2L, 3L);
	}

	@Test
	void fourDaysApartDoesNotMatch() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-10.00", "A")),
				List.of(candidate(10, DAY.plusDays(4), "-10.00", "A")));

		assertThat(result.matches()).isEmpty();
		assertThat(result.unmatched()).singleElement()
			.satisfies(unmatched -> assertThat(unmatched.reason()).isEqualTo(Reason.NO_CANDIDATE));
	}

	@Test
	void aDifferentAmountNeverMatches() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-10.00", "A")),
				List.of(candidate(10, DAY, "-10.01", "A"), candidate(11, DAY, "10.00", "A")));

		assertThat(result.matches()).isEmpty();
	}

	@Test
	void theClosestDayWins() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-10.00", "A")),
				List.of(candidate(10, DAY.plusDays(2), "-10.00", "X"), candidate(11, DAY.minusDays(1), "-10.00", "Y")));

		assertThat(result.matches().get(1L).transactionId()).isEqualTo(11L);
	}

	@Test
	void aTieOnTheDayIsBrokenByTheCounterparty() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-20.00", "CINEMARK")),
				List.of(candidate(10, DAY.plusDays(1), "-20.00", "Lanchonete"),
						candidate(11, DAY.minusDays(1), "-20.00", "Cinemark Shopping")));

		assertThat(result.matches().get(1L).transactionId()).isEqualTo(11L);
	}

	@Test
	void aTieThatTheCounterpartyDoesNotBreakIsAmbiguous() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-20.00", "ALGUEM")),
				List.of(candidate(10, DAY.plusDays(1), "-20.00", "Fulano"),
						candidate(11, DAY.minusDays(1), "-20.00", "Beltrano")));

		assertThat(result.matches()).isEmpty();
		assertThat(result.unmatched()).singleElement()
			.satisfies(unmatched -> assertThat(unmatched.reason()).isEqualTo(Reason.AMBIGUOUS));
	}

	@Test
	void aCandidateIsUsedOnlyOnce() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-55.00", "A"), old(2, DAY.plusDays(1), "-55.00", "A")),
				List.of(candidate(10, DAY, "-55.00", "A")));

		assertThat(result.matches()).containsOnlyKeys(1L);
		assertThat(result.unmatched()).singleElement()
			.satisfies(unmatched -> assertThat(unmatched.transaction().id()).isEqualTo(2L));
	}

	@Test
	void aCloserPairIsNotStolenByAFartherOne() {
		// a antiga 1 está a 2 dias do candidato 10; a 2 está no mesmo dia dele e a 3 dias do 11
		Result result = NameMatcher.match(
				List.of(old(1, DAY.minusDays(2), "-55.00", "A"), old(2, DAY, "-55.00", "A")),
				List.of(candidate(10, DAY, "-55.00", "A"), candidate(11, DAY.minusDays(3), "-55.00", "A")));

		assertThat(result.matches().get(2L).transactionId()).isEqualTo(10L);
		assertThat(result.matches().get(1L).transactionId()).isEqualTo(11L);
	}

	private static V0Transaction old(long id, LocalDate day, String amount, String counterparty) {
		return new V0Transaction(id, "00.123456-7", day, new BigDecimal(amount), counterparty, null);
	}

	private static Candidate candidate(long id, LocalDate day, String amount, String name) {
		return new Candidate(id, day, new BigDecimal(amount), name);
	}

	@Test
	void aCandidateIsUsedByOneOldTransactionOnly() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-10.00", "A"), old(2, DAY, "-10.00", "A")),
				List.of(candidate(10, DAY, "-10.00", "A")));

		assertThat(result.matches()).containsOnlyKeys(1L);
		assertThat(result.unmatched()).singleElement().satisfies(unmatched -> {
			assertThat(unmatched.transaction().id()).isEqualTo(2L);
			assertThat(unmatched.reason()).isEqualTo(Reason.NO_CANDIDATE);
		});
	}

	@Test
	void twoCandidatesAreTiedByTheCounterpartyOrLeftAmbiguous() {
		Candidate mercado = candidate(10, DAY, "-10.00", "MERCADO BOM PRECO");
		Candidate padaria = candidate(11, DAY, "-10.00", "PADARIA CENTRAL");

		Result tied = NameMatcher.match(List.of(old(1, DAY, "-10.00", "MERCADO")), List.of(mercado, padaria));
		Result ambiguous = NameMatcher.match(List.of(old(2, DAY, "-10.00", "FARMACIA")), List.of(mercado, padaria));

		assertThat(tied.matches()).containsEntry(1L, mercado);
		assertThat(ambiguous.matches()).isEmpty();
		assertThat(ambiguous.unmatched()).singleElement()
			.satisfies(unmatched -> assertThat(unmatched.reason()).isEqualTo(Reason.AMBIGUOUS));
	}

	@Test
	void aSingleCandidateOfAnotherAmountDoesNotMatchEither() {
		Result result = NameMatcher.match(List.of(old(1, DAY, "-10.00", "A")),
				List.of(candidate(10, DAY, "-10.01", "A")));

		assertThat(result.matches()).isEmpty();
		assertThat(result.unmatched()).singleElement()
			.satisfies(unmatched -> assertThat(unmatched.reason()).isEqualTo(Reason.NO_CANDIDATE));
	}
}
