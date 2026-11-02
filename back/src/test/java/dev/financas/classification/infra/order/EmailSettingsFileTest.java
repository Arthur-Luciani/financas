package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.financas.classification.application.order.EmailSettingsStore.Update;
import dev.financas.sources.application.connection.PluggySettingsStore;

/** Os segredos fora do {@code toString} e a gravação atômica do {@code email.properties} (ADR-0044). */
class EmailSettingsFileTest {

	@TempDir
	Path dir;

	private EmailSettings settings(Path file) {
		return new EmailSettings(file.toString(), "http://localhost:11434", "m", Clock.systemUTC());
	}

	@Test
	void secretsNeverShowInToString() {
		assertThat(new Update("a@b.c", "segredo-1", null, null, null, null).toString()).doesNotContain("segredo-1");
		assertThat(new PluggySettingsStore.Update("id", "segredo-2", null, null).toString()).doesNotContain("segredo-2");
		assertThat(new EmailSettings.Credentials("a@b.c", "segredo-3").toString()).doesNotContain("segredo-3");
	}

	@Test
	void savingLeavesNoTemporaryFileAndKeepsTheOldFileWhenTheWriteFails() throws IOException {
		Path file = dir.resolve("email.properties");
		EmailSettings settings = settings(file);
		settings.save(new Update("a@b.c", "senha", null, null, null, null));
		assertThat(dir.toFile().list()).containsExactly("email.properties");

		// o destino é uma pasta onde o arquivo deveria entrar: a troca falha e o arquivo antigo continua
		Path blocked = dir.resolve("bloqueado");
		Files.createDirectories(blocked.resolve("email.properties"));
		Files.writeString(blocked.resolve("email.properties").resolve("x"), "x", StandardCharsets.UTF_8);
		org.assertj.core.api.Assertions.assertThatThrownBy(
				() -> settings(blocked.resolve("email.properties")).save(new Update("z", "z", null, null, null, null)))
			.isInstanceOf(IllegalStateException.class);
		assertThat(blocked.toFile().list()).containsExactly("email.properties");
		assertThat(Files.readString(file, StandardCharsets.UTF_8)).contains("usuario=a@b.c");
	}
}
