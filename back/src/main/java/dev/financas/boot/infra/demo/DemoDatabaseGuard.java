package dev.financas.boot.infra.demo;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.springframework.core.env.Environment;

/**
 * A segunda camada do isolamento (ADR-0024, item 2): mesmo que o {@link DemoEnvironment} seja contornado,
 * o banco da demonstração tem de estar dentro de {@code cofre.demo.dir} e fora das pastas dos dados reais.
 */
public final class DemoDatabaseGuard {

	private DemoDatabaseGuard() {
	}

	public static void check(Path dbPath, Environment environment) {
		check(dbPath, environment, Paths.get(System.getProperty("user.home")), System.getenv("ProgramData"));
	}

	static void check(Path dbPath, Environment environment, Path userHome, String programData) {
		String demoDir = environment.getProperty("cofre.demo.dir");
		if (demoDir == null || demoDir.isBlank()) {
			throw new IllegalStateException("A demonstração precisa de cofre.demo.dir (a pasta dos dados fictícios).");
		}
		Path db = DemoFolders.absolute(dbPath);
		Path dir = DemoFolders.absolute(Paths.get(demoDir));
		List<Path> protectedDirs = DemoFolders.protectedDirs(userHome, programData,
				environment.getProperty("cofre.demo.protected-dirs"));
		if (!db.startsWith(dir) || protectedDirs.stream().anyMatch(db::startsWith)) {
			throw new IllegalStateException("A demonstração recusou o banco " + db + ": ele tem de ficar dentro de "
					+ dir + " e longe dos dados reais.");
		}
	}
}
