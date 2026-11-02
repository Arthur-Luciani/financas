package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

/**
 * O perfil {@code demo} força o ambiente por cima de tudo (variáveis, linha de comando) e recusa subir
 * se o diretório da demonstração chegar perto dos dados reais (ADR-0024, item 2).
 */
class DemoEnvironmentTest {

	private static final Instant NOW = Instant.parse("2026-10-19T15:00:00Z");

	@TempDir
	Path root;

	Path home;

	Path programData;

	Path demoDir;

	@BeforeEach
	void setUp() throws IOException {
		home = Files.createDirectories(root.resolve("home"));
		programData = Files.createDirectories(root.resolve("ProgramData"));
		demoDir = root.resolve("demo");
	}

	private DemoEnvironment demo() {
		return new DemoEnvironment(home, programData.toString(), Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private MockEnvironment environment(String... properties) {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles("demo");
		environment.setProperty("cofre.demo.dir", demoDir.toString());
		for (int i = 0; i < properties.length; i += 2) {
			environment.setProperty(properties[i], properties[i + 1]);
		}
		return environment;
	}

	@Test
	void doesNothingWithoutTheDemoProfile() {
		MockEnvironment environment = new MockEnvironment();
		environment.setProperty("cofre.demo.dir", demoDir.toString());

		demo().postProcessEnvironment(environment, null);

		assertThat(environment.getProperty("cofre.pluggy.enabled")).isNull();
		assertThat(environment.getProperty("cofre.data.db-path")).isNull();
		assertThat(demoDir).doesNotExist();
	}

	@Test
	void putsTheDatabaseInTheDemoFolderNoMatterWhatWasConfigured() {
		MockEnvironment environment = environment("cofre.data.db-path", home.resolve(".financas/cofre.db").toString());
		// a variável de ambiente e a linha de comando também vêm à frente do cofre-demo.yml
		environment.getPropertySources()
			.addFirst(new MapPropertySource("commandLineArgs",
					java.util.Map.of("cofre.data.db-path", home.resolve(".financas/cofre.db").toString())));

		demo().postProcessEnvironment(environment, null);

		assertThat(environment.getProperty("cofre.data.db-path"))
			.isEqualTo(demoDir.toAbsolutePath().resolve("cofre-demo-" + NOW.toEpochMilli() + ".db").toString());
	}

	@Test
	void turnsOffPluggyTheSchedulerAndTheCredentials() {
		MockEnvironment environment = environment("cofre.pluggy.enabled", "true", "cofre.pluggy.sync.enabled", "true",
				"cofre.pluggy.client-id", "id-real", "cofre.pluggy.client-secret", "segredo-real",
				"cofre.pluggy.credentials-file", home.resolve(".financas/pluggy.properties").toString(),
				"cofre.pluggy.base-url", "https://api.pluggy.ai", "cofre.cnpj.base-url", "https://cnpj.exemplo.invalid", "cofre.email.enabled", "false",
				"cofre.email.credentials-file", home.resolve(".financas/email.properties").toString(), "cofre.update.enabled", "true",
				"cofre.update.token-file", programData.resolve("Domus/Cofre/dados/atualizacao.properties").toString());

		demo().postProcessEnvironment(environment, null);

		assertThat(environment.getProperty("cofre.pluggy.enabled")).isEqualTo("false");
		assertThat(environment.getProperty("cofre.pluggy.sync.enabled")).isEqualTo("false");
		assertThat(environment.getProperty("cofre.pluggy.client-id")).isEmpty();
		assertThat(environment.getProperty("cofre.pluggy.client-secret")).isEmpty();
		assertThat(environment.getProperty("cofre.pluggy.base-url")).isEqualTo("http://127.0.0.1:9");
		assertThat(environment.getProperty("cofre.cnpj.base-url")).isEqualTo("http://127.0.0.1:9");
		assertThat(Path.of(environment.getProperty("cofre.pluggy.credentials-file")).startsWith(demoDir)).isTrue();
		assertThat(environment.getProperty("cofre.email.enabled")).isEqualTo("true");
		assertThat(Path.of(environment.getProperty("cofre.email.credentials-file")).startsWith(demoDir)).isTrue();
		assertThat(environment.getProperty("cofre.update.enabled")).isEqualTo("false");
		assertThat(Path.of(environment.getProperty("cofre.update.token-file")).startsWith(demoDir)).isTrue();
		assertThat(Path.of(environment.getProperty("cofre.update.state-dir")).startsWith(demoDir)).isTrue();
	}

	@Test
	void refusesToStartWithTheOldAppMigrationConfigured() {
		MockEnvironment environment = environment("cofre.migration.v0-db", home.resolve(".financas/financas.db").toString());

		assertThatThrownBy(() -> demo().postProcessEnvironment(environment, null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("migração do app antigo");
	}

	@Test
	void refusesADemoFolderInsideTheUserHomeDataFolder() {
		demoDir = home.resolve(".financas/demo");

		assertThatThrownBy(() -> demo().postProcessEnvironment(environment(), null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("dados reais");
	}

	@Test
	void refusesADemoFolderInsideTheInstalledDataFolder() {
		demoDir = programData.resolve("Domus/Cofre/dados");

		assertThatThrownBy(() -> demo().postProcessEnvironment(environment(), null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("dados reais");
	}

	@Test
	void refusesADemoFolderThatContainsTheRealDataFolders() {
		// o user.home inteiro, ou o ProgramData inteiro, contêm a pasta protegida
		demoDir = home;
		assertThatThrownBy(() -> demo().postProcessEnvironment(environment(), null))
			.isInstanceOf(IllegalStateException.class);

		demoDir = programData;
		assertThatThrownBy(() -> demo().postProcessEnvironment(environment(), null))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void refusesAnExtraProtectedFolder() {
		Path other = root.resolve("outro-app");
		demoDir = other.resolve("demo");

		assertThatThrownBy(() -> demo().postProcessEnvironment(
				environment("cofre.demo.protected-dirs", other.toString()), null))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void refusesAFolderThatAlreadyHasACofreDb() throws IOException {
		Files.createDirectories(demoDir);
		Files.writeString(demoDir.resolve("cofre.db"), "dados");

		assertThatThrownBy(() -> demo().postProcessEnvironment(environment(), null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("cofre.db");
		assertThat(demoDir.resolve("cofre.db")).hasContent("dados");
	}

	@Test
	void cleansOnlyThePreviousDemoDatabasesAndTheBackups() throws IOException {
		Files.createDirectories(demoDir.resolve("backups"));
		Files.writeString(demoDir.resolve("backups/antes.db"), "x");
		for (String name : new String[] { "cofre-demo-1.db", "cofre-demo-1.db-wal", "cofre-demo-1.db-shm" }) {
			Files.writeString(demoDir.resolve(name), "x");
		}
		Files.writeString(demoDir.resolve("minha-nota.txt"), "fica");
		Files.writeString(demoDir.resolve("outro.db"), "fica");

		demo().postProcessEnvironment(environment(), null);

		assertThat(demoDir.resolve("backups")).doesNotExist();
		assertThat(demoDir.resolve("cofre-demo-1.db")).doesNotExist();
		assertThat(demoDir.resolve("cofre-demo-1.db-wal")).doesNotExist();
		assertThat(demoDir.resolve("cofre-demo-1.db-shm")).doesNotExist();
		assertThat(demoDir.resolve("minha-nota.txt")).hasContent("fica");
		assertThat(demoDir.resolve("outro.db")).hasContent("fica");
	}

	@Test
	void createsTheFolderWhenItDoesNotExist() {
		demo().postProcessEnvironment(environment(), null);

		assertThat(demoDir).isDirectory();
	}
}
