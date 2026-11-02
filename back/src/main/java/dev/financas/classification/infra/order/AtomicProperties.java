package dev.financas.classification.infra.order;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** Lê e grava um arquivo {@code .properties} em UTF-8; a gravação é atômica (temporário na mesma pasta e {@code move}). */
final class AtomicProperties {

	private AtomicProperties() {
	}

	static Properties read(Path file) throws IOException {
		Properties properties = new Properties();
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				properties.load(reader);
			}
		}
		return properties;
	}

	/** No Windows o destino lido por outra thread recusa a troca por um instante: tenta algumas vezes. */
	private static void move(Path temp, Path file) throws IOException {
		for (int attempt = 1;; attempt++) {
			try {
				try {
					Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
				}
				catch (AtomicMoveNotSupportedException e) {
					Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
				}
				return;
			}
			catch (AccessDeniedException e) {
				if (attempt == 5) {
					throw e;
				}
				try {
					Thread.sleep(100L * attempt);
				}
				catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	static void write(Path file, Properties properties) throws IOException {
		Path dir = file.toAbsolutePath().getParent();
		Files.createDirectories(dir);
		Path temp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
		try {
			try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
				properties.store(writer, null);
			}
			move(temp, file);
		}
		finally {
			Files.deleteIfExists(temp);
		}
	}
}
