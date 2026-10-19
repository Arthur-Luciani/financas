package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

/** A guarda na abertura do banco: só dentro da pasta da demonstração e longe dos dados reais. */
class DemoDatabaseGuardTest {

	@TempDir
	Path root;

	private void check(Path db) {
		MockEnvironment environment = new MockEnvironment().withProperty("cofre.demo.dir",
				root.resolve("demo").toString());
		DemoDatabaseGuard.check(db, environment, root.resolve("home"), root.resolve("ProgramData").toString());
	}

	@Test
	void acceptsADatabaseInsideTheDemoFolder() {
		assertThatCode(() -> check(root.resolve("demo/cofre-demo-1.db"))).doesNotThrowAnyException();
	}

	@Test
	void refusesADatabaseOutsideTheDemoFolder() {
		assertThatThrownBy(() -> check(root.resolve("outro/cofre.db"))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void refusesTheRealDataFolders() {
		assertThatThrownBy(() -> check(root.resolve("home/.financas/cofre.db")))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> check(root.resolve("ProgramData/Domus/Cofre/dados/cofre.db")))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void refusesADatabasePathThatEscapesWithDots() {
		assertThatThrownBy(() -> check(root.resolve("demo/../home/.financas/cofre.db")))
			.isInstanceOf(IllegalStateException.class);
	}
}
