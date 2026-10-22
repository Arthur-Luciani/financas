package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.migration.NameMatcher.Reason;
import dev.financas.boot.domain.migration.NameMatcher.Unmatched;

class MigrationReportTest {

	private final Unmatched unmatched = new Unmatched(new V0Transaction(1, "Conta", LocalDate.of(2026, 9, 10),
			new BigDecimal("-10.00"), "MERCADO", null), Reason.NO_CANDIDATE);

	@Test
	void theBuilderGathersEveryCountAndEveryLine() {
		MigrationReport report = MigrationReport.builder()
			.categories(5, 2, 1)
			.payees(7, 3)
			.learnedNames(11)
			.rules(4)
			.ignoredRecurring(6)
			.leftOut("Regra 9")
			.leftOut("Regra 10")
			.toCheck("Favorecido X")
			.unmatched(List.of(unmatched))
			.build();

		assertThat(report).isEqualTo(new MigrationReport(5, 2, 1, 7, 3, 11, 4, 6, List.of("Regra 9", "Regra 10"),
				List.of("Favorecido X"), List.of(unmatched)));
	}

	@Test
	void anEmptyBuilderGivesAnEmptyReport() {
		MigrationReport report = MigrationReport.builder().build();

		assertThat(report).isEqualTo(new MigrationReport(0, 0, 0, 0, 0, 0, 0, 0, List.of(), List.of(), List.of()));
	}

	@Test
	void theReportKeepsACopyOfTheLists() {
		List<String> lines = new ArrayList<>(List.of("a"));

		MigrationReport report = new MigrationReport(0, 0, 0, 0, 0, 0, 0, 0, lines, List.of(), List.of());
		lines.add("b");

		assertThat(report.leftOut()).containsExactly("a");
	}
}
