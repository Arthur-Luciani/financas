package dev.financas.boot.support.sensors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O relatório dos sensores do banco (ADR-0052, item 3): um arquivo por execução, sem achado repetido. */
class SensorReportTest {

	private static final Finding FULL_READ = new Finding("Leitura completa", "Foo.bar (Foo.java:10)",
			"chama X.findAll()", "filtre no SQL");

	private static final Finding OTHER = new Finding("Comando repetido", "GET /api/x", "SELECT 2x", "leia uma vez");

	@Test
	void twoEqualFindingsAreOne(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("sensores").resolve("resumo.md");
		SensorReport report = new SensorReport(file);

		report.report("Leitura completa", List.of(FULL_READ));
		report.report("Leitura completa",
				List.of(new Finding("Leitura completa", "Foo.bar (Foo.java:10)", "chama X.findAll()", "filtre no SQL")));
		report.report("Comando repetido", List.of(OTHER));

		List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		assertThat(report.count()).isEqualTo(2);
		assertThat(lines.get(0)).isEqualTo("# Sensores do banco: 2 achados");
		assertThat(lines).contains("## Leitura completa (1)", "## Comando repetido (1)")
			.containsOnlyOnce("- " + FULL_READ.line());
	}

	@Test
	void withoutFindingsItSaysSo(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("resumo.md");
		SensorReport report = new SensorReport(file);

		report.report("Leitura completa", List.of());

		String text = Files.readString(file, StandardCharsets.UTF_8);
		assertThat(text).startsWith("# Sensores do banco: nenhum achado\n")
			.contains("## Leitura completa (0)\n\nModo: falha (reprova).\n\nNenhum achado.");
	}

	@Test
	void theDetailGoesAfterTheFindingsOfItsSection(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("resumo.md");
		SensorReport report = new SensorReport(file);

		report.detail("Escala", "| rota | pouco |\n|---|---|\n| antiga | 1 |");
		report.detail("Escala", "| rota | pouco |\n|---|---|\n| GET /api/x | 2 |");
		report.report("Escala", List.of(new Finding("Escala", "GET /api/x", "linhas: 2 e 9", "filtre no SQL")));

		String text = Files.readString(file, StandardCharsets.UTF_8);
		assertThat(text).contains("""
				## Escala (1)

				Modo: falha (reprova).

				- GET /api/x: linhas: 2 e 9. Correção: filtre no SQL

				| rota | pouco |
				|---|---|
				| GET /api/x | 2 |
				""").doesNotContain("antiga");
	}

	@Test
	void aFindingOfAnotherSensorIsRefused(@TempDir Path folder) {
		SensorReport report = new SensorReport(folder.resolve("resumo.md"));

		assertThatThrownBy(() -> report.report("Leitura completa", List.of(OTHER)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void onlyTheFailModeFails() {
		assertThatCode(() -> SensorReport.failIfNeeded(SensorMode.WARN, List.of(FULL_READ))).doesNotThrowAnyException();
		assertThatCode(() -> SensorReport.failIfNeeded(SensorMode.FAIL, List.of())).doesNotThrowAnyException();
		assertThatThrownBy(() -> SensorReport.failIfNeeded(SensorMode.FAIL, List.of(FULL_READ, OTHER)))
			.isInstanceOf(AssertionError.class)
			.hasMessageStartingWith("2 achado(s) dos sensores do banco")
			.hasMessageContaining("[Leitura completa] Foo.bar (Foo.java:10)")
			.hasMessageContaining("[Comando repetido] GET /api/x");
	}

}
