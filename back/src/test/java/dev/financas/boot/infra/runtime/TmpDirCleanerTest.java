package dev.financas.boot.infra.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * O {@code tmp} do serviço é esvaziado a cada subida (ADR-0025, item 5): só o que está dentro da
 * pasta configurada, nunca a pasta, nunca fora dela; sem pasta configurada, nada.
 */
class TmpDirCleanerTest {

	@TempDir
	Path root;

	@Test
	void emptiesTheConfiguredFolderAndKeepsIt() throws IOException {
		Path tmp = Files.createDirectories(root.resolve("tmp"));
		Files.writeString(tmp.resolve("sqlite-3.50-sqlitejdbc.dll"), "x");
		Files.writeString(Files.createDirectories(tmp.resolve("tomcat.8081/work")).resolve("a.txt"), "x");

		int removed = TmpDirCleaner.clean(tmp.toString());

		assertThat(removed).isEqualTo(4);
		assertThat(tmp).isEmptyDirectory();
	}

	@Test
	void neverTouchesWhatIsOutsideTheFolder() throws IOException {
		Path tmp = Files.createDirectories(root.resolve("tmp"));
		Path sibling = Files.writeString(root.resolve("cofre.db"), "dados");
		Files.writeString(tmp.resolve("a.txt"), "x");

		TmpDirCleaner.clean(tmp.toString());

		assertThat(sibling).hasContent("dados");
	}

	@Test
	void doesNothingWithoutAConfiguredFolder() throws IOException {
		Path file = Files.writeString(root.resolve("a.txt"), "x");

		assertThat(TmpDirCleaner.clean("")).isZero();
		assertThat(TmpDirCleaner.clean(null)).isZero();
		assertThat(file).exists();
	}

	@Test
	void aMissingFolderIsNotAnError() {
		assertThat(TmpDirCleaner.clean(root.resolve("nao-existe").toString())).isZero();
	}

	@Test
	void refusesTheRootOfADrive() {
		Path driveRoot = root.getRoot();

		assertThat(TmpDirCleaner.clean(driveRoot.toString())).isZero();
	}
}
