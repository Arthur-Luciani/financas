package dev.financas.boot.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;

/**
 * O banco do app antigo para os testes da migração (R7): o {@code v0/financas-v0.db}, gerado pelas
 * migrações V1 a V16 do app antigo antes de elas saírem do repositório (só o schema), com os dados
 * fictícios do {@code v0/financas-v0-dados.sql}.
 */
public final class V0Fixture {

	private V0Fixture() {
	}

	/** Uma cópia do banco antigo com os dados, em {@code dir}. */
	public static Path copyTo(Path dir) {
		Path db = emptyCopyTo(dir);
		execute(db, read("/v0/financas-v0-dados.sql"));
		return db;
	}

	/** Uma cópia do banco antigo só com o schema (e as categorias que a V2 semeia). */
	public static Path emptyCopyTo(Path dir) {
		Path db = dir.resolve("financas.db");
		try (InputStream in = V0Fixture.class.getResourceAsStream("/v0/financas-v0.db")) {
			Files.createDirectories(dir);
			Files.copy(in, db, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return db;
	}

	/** Roda comandos SQL no banco, um por linha terminada em ";" (as linhas "--" são comentário). */
	public static void execute(Path db, String sql) {
		try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + db);
				Statement statement = connection.createStatement()) {
			for (String command : Arrays.stream(sql.split(";\\s*\\R")).map(V0Fixture::withoutComments).toList()) {
				if (!command.isBlank()) {
					statement.execute(command);
				}
			}
		}
		catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String withoutComments(String command) {
		return command.lines().filter(line -> !line.strip().startsWith("--")).reduce("", (a, b) -> a + "\n" + b).strip();
	}

	private static String read(String resource) {
		try (InputStream in = V0Fixture.class.getResourceAsStream(resource)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
