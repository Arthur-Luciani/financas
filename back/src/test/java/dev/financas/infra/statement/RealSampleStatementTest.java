package dev.financas.infra.statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import dev.financas.domain.statement.BalanceCheck;
import dev.financas.domain.statement.ParsedStatement;

/**
 * Le os extratos reais em {@code amostras/} (pasta no .gitignore, so existe na maquina do
 * usuario) e exige que os saldos confiram. Sem a pasta, o teste e pulado - nunca falha por
 * falta de dados pessoais.
 */
class RealSampleStatementTest {

	private static final Path SAMPLES = Path.of("..", "amostras");

	@Test
	void everyRealSampleReconcilesToTheCent() throws IOException {
		List<Path> pdfs = samplePdfs();
		assumeTrue(!pdfs.isEmpty(), "Sem extratos reais em " + SAMPLES.toAbsolutePath());

		ContentStatementReader reader = new ContentStatementReader(List.of(new SantanderStatementParser()));
		for (Path pdf : pdfs) {
			ParsedStatement statement = reader.read(Files.readAllBytes(pdf));
			BalanceCheck check = statement.checkBalances();

			assertThat(check.ok())
				.as("%s (%s): esperado %s, lido %s, primeiro dia divergente %s", pdf.getFileName(),
						statement.period(), check.expectedClosing(), check.computedClosing(),
						check.firstMismatchDate())
				.isTrue();
			assertThat(statement.lines()).isNotEmpty();
		}
	}

	private static List<Path> samplePdfs() throws IOException {
		if (!Files.isDirectory(SAMPLES)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(SAMPLES)) {
			return files.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".pdf")).sorted().toList();
		}
	}
}
